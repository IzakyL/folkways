package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.Rubble;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Search;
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
import java.util.LinkedHashSet;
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
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Members reserve individual stops. Only the source and its contents are shared across the order. */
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
    @Nullable private final UUID issuer;
    private final Map<UUID, Stop> assignments = new HashMap<>();
    private final Set<BlockPos> reserved = new HashSet<>();
    private final Set<BlockPos> exhausted = new HashSet<>();
    private final Map<UUID, Map<BlockPos, Failure>> failures = new HashMap<>();
    // Containers someone had no room for, and the members who opened them to find that out.
    private final Map<BlockPos, Set<UUID>> crowdedOut = new HashMap<>();

    private record Stop(BlockPos target, WorldPos footing) {}
    private record Failure(BlockPos from, BlockPos footing, boolean retried) {}

    AreaLoot(UnitGroups owner, Body leader, BlockPos first, BlockPos second, @Nullable UUID issuer) {
        this.owner = owner;
        this.issuer = issuer;
        level = (ServerLevel) leader.mob().level();
        area = BoundingBox.fromCorners(first, second);
        if (area.getXSpan() > UnitGroups.MAX_LOOT_SIDE || area.getYSpan() > UnitGroups.MAX_LOOT_SIDE
                || area.getZSpan() > UnitGroups.MAX_LOOT_SIDE) {
            throw new IllegalArgumentException("loot area too large");
        }
    }

    Optional<WorldPos> pickup(Body body) {
        var current = assignments.get(body.id());
        if (current != null) return Optional.of(current.footing());
        if (body.mob().level() != level) return Optional.empty();
        var here = body.mob().blockPosition();
        var failed = failures.getOrDefault(body.id(), Map.of());
        var threats = new ArrayList<BlockPos>();
        var containers = new ArrayList<BlockPos>();
        var retry = new ArrayList<BlockPos>();
        for (int x = area.minX() >> 4; x <= area.maxX() >> 4; x++) {
            for (int z = area.minZ() >> 4; z <= area.maxZ() >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if (!area.isInside(pos) || reserved.contains(pos) || exhausted.contains(pos)) return;
                    var failure = failed.get(pos);
                    if (failure != null && failure.retried()) return;
                    boolean deferred = failure != null && failure.from().closerThan(here, RETRY_FROM);
                    if (spawner(entity)) {
                        // Even without another stop to move us away, try mining from a different side once.
                        if (deferred) retry.add(pos);
                        else threats.add(pos);
                    } else if (entity instanceof Container box) {
                        if (!mayTake(body, pos, box)) crowdedOut.computeIfAbsent(pos, ignored -> new HashSet<>());
                        else if (!deferred) containers.add(pos);
                    }
                });
            }
        }
        threats.sort(Comparator.comparingDouble(here::distSqr));
        containers.sort(Comparator.comparingDouble(here::distSqr));
        var candidates = new ArrayList<>(threats);
        candidates.addAll(containers);
        candidates.addAll(retry);
        if (candidates.isEmpty()) return Optional.empty();
        var excluded = excluded();
        for (var pos : candidates) {
            if (source(pos, excluded).isEmpty()) continue;
            var footing = approach(body, pos, failed.get(pos));
            if (footing.isPresent()) {
                assignments.put(body.id(), new Stop(pos, footing.get()));
                reserved.add(pos);
                return footing;
            }
        }
        return Optional.empty();
    }

    Map<UUID, BlockPos> targets() {
        var result = new HashMap<UUID, BlockPos>();
        assignments.forEach((member, stop) -> result.put(member, stop.target()));
        return Map.copyOf(result);
    }

    boolean assigned(UUID member) {
        return assignments.containsKey(member);
    }

    boolean busy() {
        return !assignments.isEmpty();
    }

    void release(UUID member) {
        var stop = assignments.remove(member);
        if (stop != null) reserved.remove(stop.target());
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

    /** A failed approach is evidence about this member only. Another can take the same stop immediately. */
    void skip(Body body) {
        var stop = assignments.get(body.id());
        if (stop == null) return;
        release(body.id());
        var failed = failures.computeIfAbsent(body.id(), ignored -> new HashMap<>());
        failed.put(stop.target(), new Failure(body.mob().blockPosition(), stop.footing().cell(),
            failed.containsKey(stop.target())));
    }

    boolean withinReach(Body body) {
        var stop = assignments.get(body.id());
        if (stop == null || body.mob().level() != level) return false;
        var feet = body.mob().blockPosition();
        return Reach.withinReach(feet, stop.target()) && Reach.inSight(level, feet, stop.target());
    }

    void arrived(Body body) {
        if (!withinReach(body)) {
            skip(body);
            return;
        }
        var pos = assignments.get(body.id()).target();
        release(body.id());
        var target = source(pos, excluded()).orElse(null);
        if (target == null) return;
        if (spawner(target)) {
            mine(body, pos, target);
        } else if (target instanceof Container box && hasSpace(body)) {
            // A full carrier leaves the remainder available to the next member, including personal loot.
            boolean personal = personal(target);
            Container contents = personal
                ? commander().flatMap(player -> LootrContainers.open(target, player)).orElse(null)
                : box;
            if (contents == null) {
                exhausted.add(pos);
                return;
            }
            boolean collected = collect(body, contents);
            if (contents.isEmpty()) {
                if (personal || !collected) exhausted.add(pos);
            } else if (!fits(body, contents)) {
                crowdedOut.computeIfAbsent(pos, ignored -> new HashSet<>()).add(body.id());
            } else if (!collected) {
                exhausted.add(pos);
            }
        }
    }

    private void mine(Body body, BlockPos stop, BlockEntity target) {
        var miner = body.mob();
        var state = target.getBlockState();
        var drops = Rubble.clear(level, miner, Map.of(stop, state),
            Map.of(stop, state.getFluidState().createLegacyBlock()), miner.getMainHandItem());
        WorkNoise.broke(stop, state).sound(level, miner);
        var loot = new SimpleContainer(drops.toArray(ItemStack[]::new));
        collect(body, loot);
        loot.removeAllItems().forEach(stack -> Block.popResource(level, stop, stack));
    }

    /** The packs are full when nothing more could go in, or when goods stayed behind that no member had room for. */
    boolean full(List<Body> squad) {
        if (squad.stream().noneMatch(this::hasSpace)) return true;
        var excluded = excluded();
        return crowdedOut.keySet().stream().filter(pos -> !exhausted.contains(pos))
            .anyMatch(pos -> source(pos, excluded).filter(entity -> entity instanceof Container box
                && squad.stream().noneMatch(body -> mayTake(body, pos, box))).isPresent());
    }

    /** Room for something: an empty cell, or a stack that can still grow. What a closed container holds decides the rest. */
    private boolean hasSpace(Body body) {
        var pack = body.pack();
        for (int slot = 0; slot < pack.getContainerSize(); slot++) {
            var stack = pack.getItem(slot);
            if (stack.isEmpty() || stack.getCount() < pack.slotLimit(slot, stack)) return true;
        }
        return false;
    }

    private boolean mayTake(Body body, BlockPos pos, Container box) {
        return hasSpace(body) && !crowdedOut.getOrDefault(pos, Set.of()).contains(body.id())
            && (box instanceof BlockEntity entity && personal(entity) || !Containers.known(box) || fits(body, box));
    }

    private static boolean fits(Body body, Container contents) {
        for (int index = 0; index < contents.getContainerSize(); index++) {
            if (body.pack().room(contents.getItem(index)) > 0) return true;
        }
        return false;
    }

    private Optional<WorldPos> approach(Body body, BlockPos at, @Nullable Failure failed) {
        var here = body.mob().blockPosition();
        var feet = Reach.footingsAround(level, at, 2, 2).stream()
            .filter(cell -> !cell.equals(at.above()) && !(level.getBlockEntity(cell.below()) instanceof Container))
            .filter(cell -> level.getFluidState(cell).isEmpty() && level.getFluidState(cell.above()).isEmpty())
            .filter(cell -> Reach.inSight(level, cell, at))
            .sorted(Comparator.comparing((BlockPos cell) -> failed != null && cell.equals(failed.footing()))
                .thenComparing(cell -> cell.getY() > at.getY())
                .thenComparingDouble(at::distSqr)
                .thenComparingDouble(here::distSqr))
            .toList();
        var candidates = new LinkedHashSet<BlockPos>();
        for (var cell : feet) {
            try {
                owner.commands.validate(body, WorldSpaces.at(level, cell));
                candidates.add(cell);
            } catch (IllegalArgumentException unavailable) {
                // Another side may still be in command range.
            }
        }
        if (candidates.isEmpty()) return Optional.empty();
        var region = new PathNavigationRegion(level, BlockPos.min(here, at).offset(-12, -8, -12),
            BlockPos.max(here, at).offset(12, 8, 12));
        // Search all sides together. A one-way drop into a tower can strand an otherwise
        // healthy carrier, so check the exit before assigning an automatic pickup.
        for (int attempt = 0; attempt < 3 && !candidates.isEmpty(); attempt++) {
            var path = new PathFinder(body.locomotion().newEvaluator(Search.from(here)), 2048)
                .findPath(region, body.mob(), attempt == 0 ? Set.of(candidates.getFirst()) : candidates, 128, 0, 1);
            if (path == null || !path.canReach()) {
                if (attempt == 0) {
                    candidates.removeFirst();
                    continue;
                }
                break;
            }
            var cell = path.getTarget();
            var back = new PathFinder(body.locomotion().newEvaluator(Search.from(cell)), 2048)
                .findPath(region, body.mob(), Set.of(here), 128, 1, 1);
            if (back != null && back.canReach()) return Optional.of(WorldSpaces.at(level, cell));
            candidates.remove(cell);
        }
        return Optional.empty();
    }

    /** Finds go in like any goods. What the resident is to keep is counted, not told apart by cell. */
    private static boolean collect(Body body, Container source) {
        boolean collected = false;
        for (int index = 0; index < source.getContainerSize(); index++) {
            int room = body.pack().room(source.getItem(index));
            if (room == 0) continue;
            var moved = source.removeItem(index, room);
            if (moved.isEmpty()) continue;
            var rest = body.pack().insert(moved);
            if (!rest.isEmpty()) body.mob().spawnAtLocation(rest);
            collected = true;
        }
        if (collected) source.setChanged();
        return collected;
    }
}
