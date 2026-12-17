package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.Rubble;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.lootr.LootrContainers;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** A transient sequence of guard moves. Loot lives in real packs even if the order is interrupted. */
final class AreaLoot {
    private static final double RETRY_FROM = 12;
    // Modded spawners can embed a BaseSpawner without extending the vanilla block entity.
    private static final ClassValue<Boolean> HOLDS_SPAWNER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                for (Class<?> c = type; c != BlockEntity.class; c = c.getSuperclass()) {
                    for (var field : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(field.getModifiers()) && BaseSpawner.class.isAssignableFrom(field.getType())) {
                            return true;
                        }
                    }
                }
            } catch (LinkageError unavailable) {
                // An unrelated field can reference a missing optional mod.
            }
            return false;
        }
    };

    private static boolean spawner(BlockEntity entity) {
        return entity instanceof SpawnerBlockEntity || entity.getBlockState().is(Blocks.SPAWNER)
            || !(entity instanceof TrialSpawnerBlockEntity) && HOLDS_SPAWNER.get(entity.getClass());
    }

    private final UnitGroups owner;
    private final ServerLevel level;
    private final BoundingBox area;
    private final BlockPos origin;
    @Nullable private final UUID issuer;
    private final Set<BlockPos> skipped = new HashSet<>();
    // A stop the squad failed to reach, and where its leader stood then: worth one more try from elsewhere.
    private final Map<BlockPos, BlockPos> unreachable = new HashMap<>();
    private final Map<BlockPos, BlockPos> failedFootings = new HashMap<>();
    private BlockPos stop;
    private BlockPos footing;

    AreaLoot(UnitGroups owner, Body leader, BlockPos first, BlockPos second, @Nullable UUID issuer) {
        this.owner = owner;
        this.issuer = issuer;
        level = (ServerLevel) leader.mob().level();
        origin = leader.mob().blockPosition();
        area = BoundingBox.fromCorners(first, second);
        if (area.getXSpan() > UnitGroups.MAX_LOOT_SIDE || area.getYSpan() > UnitGroups.MAX_LOOT_SIDE
                || area.getZSpan() > UnitGroups.MAX_LOOT_SIDE) {
            throw new IllegalArgumentException("loot area too large");
        }
    }

    Optional<PointRoute> pickup(List<Body> squad) {
        boolean room = !full(squad);
        var here = squad.getFirst().mob().blockPosition();
        var candidates = new ArrayList<BlockPos>();
        var containers = new ArrayList<BlockPos>();
        var retry = new ArrayList<BlockPos>();
        for (int x = area.minX() >> 4; x <= area.maxX() >> 4; x++) {
            for (int z = area.minZ() >> 4; z <= area.maxZ() >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if (!area.isInside(pos) || skipped.contains(pos)) return;
                    var failedAt = unreachable.get(pos);
                    boolean deferred = failedAt != null && failedAt.closerThan(here, RETRY_FROM);
                    if (spawner(entity)) {
                        // Try another side even if no other stop moved us away from the failed approach.
                        if (deferred) {
                            retry.add(pos);
                            return;
                        }
                        candidates.add(pos);
                    } else if (!deferred && room && entity instanceof Container) {
                        containers.add(pos);
                    }
                });
            }
        }
        // Clear threats outward from the entry point before a chain of pickups draws the squad away.
        candidates.sort(Comparator.comparingDouble(origin::distSqr));
        containers.sort(Comparator.comparingDouble(here::distSqr));
        candidates.addAll(containers);
        candidates.addAll(retry);
        if (candidates.isEmpty()) return Optional.empty();
        var excluded = excluded();
        for (var pos : candidates) {
            if (source(pos, excluded).isEmpty()) continue;
            var route = approach(squad, pos);
            if (route.isPresent()) {
                stop = pos;
                return route;
            }
        }
        return Optional.empty();
    }

    /** Refresh ownership on each pass and again before taking anything. */
    private Set<WorldPos> excluded() {
        // Include a possible double-chest partner just across the boundary.
        var bounds = area.inflatedBy(1);
        var cells = new HashSet<WorldPos>();
        for (var colony : Colonies.all(level.getServer())) {
            cells.addAll(colony.storesIn(level.dimension()));
            cells.addAll(Facilities.extentCells(level, colony.id()));
            colony.claims().forEach(claim -> cells.addAll(claim.what().cells()));
            for (var building : Buildings.all(colony)) {
                if (!building.anchor().in(level.dimension())) continue;
                building.cells().stream().filter(bounds::isInside).map(building.anchor()::at).forEach(cells::add);
                building.marks().cells().getOrDefault("label:cargo_hold", List.of())
                    .forEach(pos -> cells.add(building.anchor().at(pos)));
            }
        }
        return cells;
    }

    private boolean protectedAt(BlockPos pos, Set<WorldPos> excluded) {
        var at = WorldPos.of(level, pos);
        return excluded.contains(at) || Facilities.protectedAt(level, pos)
            || !StoreRule.takes(owner.colony.storeRules(at));
    }

    /** Protect both halves of colony chests, but only take slots from the selected block. */
    private Optional<BlockEntity> source(BlockPos pos, Set<WorldPos> excluded) {
        var entity = Containers.blockEntity(level, pos).orElse(null);
        if (entity == null || protectedAt(pos, excluded)) return Optional.empty();
        var state = entity.getBlockState();
        if (spawner(entity)) {
            return state.getDestroySpeed(level, pos) < 0 ? Optional.empty() : Optional.of(entity);
        }
        if (!(entity instanceof Container box)) return Optional.empty();
        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && protectedAt(pos.relative(ChestBlock.getConnectedDirection(state)), excluded)) {
            return Optional.empty();
        }
        // A personal container must never fall back to its ordinary block inventory.
        if (personal(entity)) {
            return commander().isPresent() ? Optional.of(entity) : Optional.empty();
        }
        // Do not roll an unopened loot table just to plan a route.
        return Containers.known(box) && box.isEmpty() ? Optional.empty() : Optional.of(entity);
    }

    private static boolean personal(BlockEntity entity) {
        return BuiltInRegistries.BLOCK.getKey(entity.getBlockState().getBlock()).getNamespace().equals("lootr");
    }

    private Optional<ServerPlayer> commander() {
        if (issuer == null || !OptionalIntegrations.modEnabled("lootr")) return Optional.empty();
        return Optional.ofNullable(owner.server.getPlayerList().getPlayer(issuer));
    }

    /** Set an unreachable stop aside; it gets a second route once the squad has moved well away, then no more. */
    Optional<PointRoute> skip(List<Body> squad) {
        // A blocked formation slot does not prevent a member already in reach from mining.
        var target = source(stop, excluded()).orElse(null);
        if (target != null && spawner(target)) {
            var nearby = squad.stream().filter(body -> near(body, stop)).toList();
            if (!nearby.isEmpty()) {
                mine(nearby, target);
                return pickup(squad);
            }
        }
        if (unreachable.containsKey(stop)) {
            skipped.add(stop);
        } else {
            failedFootings.put(stop, footing);
            unreachable.put(stop, squad.getFirst().mob().blockPosition());
        }
        return pickup(squad);
    }

    Optional<PointRoute> arrived(List<Body> squad) {
        var target = source(stop, excluded()).orElse(null);
        var nearby = squad.stream().filter(body -> near(body, stop)).toList();
        if (nearby.isEmpty()) {
            skipped.add(stop);
        } else if (target != null && spawner(target)) {
            mine(nearby, target);
        } else if (target instanceof Container box && nearby.stream().anyMatch(this::hasSpace)) {
            if (personal(target)) {
                // Planning cannot see when the personal inventory has been emptied.
                skipped.add(stop);
                commander().flatMap(player -> LootrContainers.open(target, player))
                    .ifPresent(loot -> collect(nearby, loot));
            } else if (!collect(nearby, box)) {
                skipped.add(stop);
            }
        } else {
            skipped.add(stop);
        }
        return pickup(squad);
    }

    private boolean collect(List<Body> nearby, Container box) {
        boolean collected = false;
        for (Body carrier : nearby) collected |= collect(carrier, box);
        return collected;
    }

    private void mine(List<Body> nearby, BlockEntity target) {
        var miner = nearby.getFirst().mob();
        var state = target.getBlockState();
        var drops = Rubble.clear(level, miner, Map.of(stop, state),
            Map.of(stop, state.getFluidState().createLegacyBlock()), miner.getMainHandItem());
        WorkNoise.broke(stop, state).sound(level, miner);
        var loot = new SimpleContainer(drops.toArray(ItemStack[]::new));
        collect(nearby, loot);
        loot.removeAllItems().forEach(stack -> Block.popResource(level, stop, stack));
    }

    boolean full(List<Body> squad) {
        return squad.stream().noneMatch(this::hasSpace);
    }

    private boolean hasSpace(Body body) {
        var pack = body.pack();
        for (int slot = 0; slot < pack.ownCells(); slot++) {
            if (pack.getItem(slot).isEmpty()) return true;
        }
        return false;
    }

    private Optional<PointRoute> approach(List<Body> squad, BlockPos at) {
        var leader = squad.getFirst().mob().blockPosition();
        // A lid can tie with the adjacent floor and pull the formation onto a nearby wall.
        var failed = failedFootings.get(at);
        var feet = Reach.footingsAround(level, at, 2, 2).stream()
            .filter(cell -> !cell.equals(at.above()))
            .filter(cell -> Reach.inSight(level, cell, at))
            .sorted(Comparator.comparing((BlockPos cell) -> cell.equals(failed))
                .thenComparing(cell -> cell.getY() > at.getY())
                .thenComparingDouble(at::distSqr)
                .thenComparingDouble(leader::distSqr))
            .limit(8).toList();
        for (var cell : feet) {
            try {
                var route = new PointRoute(owner, squad, WorldSpaces.at(level, cell));
                footing = cell;
                return Optional.of(route);
            } catch (IllegalArgumentException crowded) {
                // Try another side of the target.
            }
        }
        return Optional.empty();
    }

    boolean withinReach(List<Body> squad) {
        return squad.stream().allMatch(body -> near(body, stop));
    }

    private boolean near(Body body, BlockPos at) {
        if (body.mob().level() != level) return false;
        var feet = body.mob().blockPosition();
        return Reach.withinReach(feet, at) && Reach.inSight(level, feet, at);
    }

    /** Use empty pack cells to leave the squad's provisions untouched. */
    private boolean collect(Body body, Container source) {
        var pack = body.pack();
        boolean collected = false;
        int slot = 0;
        for (int index = 0; index < source.getContainerSize(); index++) {
            var stack = source.getItem(index);
            if (stack.isEmpty()) continue;
            while (slot < pack.ownCells() && !pack.getItem(slot).isEmpty()) slot++;
            if (slot >= pack.ownCells()) break;
            var moved = source.removeItem(index, pack.slotLimit(slot, stack));
            if (moved.isEmpty()) continue;
            pack.setItem(slot++, moved);
            collected = true;
        }
        if (collected) source.setChanged();
        return collected;
    }
}
