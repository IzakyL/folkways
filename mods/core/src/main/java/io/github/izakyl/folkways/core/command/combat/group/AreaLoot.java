package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** A transient sequence of guard moves. Loot lives in real packs even if the order is interrupted. */
final class AreaLoot {
    private final UnitGroups owner;
    private final ServerLevel level;
    private final BoundingBox area;
    private final Set<BlockPos> skipped = new HashSet<>();
    private BlockPos chest;

    AreaLoot(UnitGroups owner, Body leader, BlockPos first, BlockPos second) {
        this.owner = owner;
        level = (ServerLevel) leader.mob().level();
        area = BoundingBox.fromCorners(first, second);
        if (area.getXSpan() > UnitGroups.MAX_LOOT_SIDE || area.getYSpan() > UnitGroups.MAX_LOOT_SIDE
                || area.getZSpan() > UnitGroups.MAX_LOOT_SIDE) {
            throw new IllegalArgumentException("loot area too large");
        }
    }

    Optional<PointRoute> pickup(List<Body> squad) {
        if (squad.stream().noneMatch(this::hasSpace)) return Optional.empty();
        var here = squad.getFirst().mob().blockPosition();
        var candidates = new ArrayList<BlockPos>();
        for (int x = area.minX() >> 4; x <= area.maxX() >> 4; x++) {
            for (int z = area.minZ() >> 4; z <= area.maxZ() >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if (area.isInside(pos) && entity instanceof Container) candidates.add(pos);
                });
            }
        }
        if (candidates.isEmpty()) return Optional.empty();
        candidates.sort(Comparator.comparingDouble(here::distSqr));
        var excluded = excluded();
        for (var pos : candidates) {
            if (skipped.contains(pos) || source(pos, excluded).isEmpty()) continue;
            var route = approach(squad, pos);
            if (route.isPresent()) {
                chest = pos;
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
    private Optional<Container> source(BlockPos pos, Set<WorldPos> excluded) {
        var entity = Containers.blockEntity(level, pos).orElse(null);
        if (!(entity instanceof Container box) || protectedAt(pos, excluded)) {
            return Optional.empty();
        }
        var state = entity.getBlockState();
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && protectedAt(pos.relative(ChestBlock.getConnectedDirection(state)), excluded)) {
            return Optional.empty();
        }
        // Do not roll an unopened loot table just to plan a route.
        return Containers.known(box) && box.isEmpty() ? Optional.empty() : Optional.of(box);
    }

    Optional<PointRoute> arrived(List<Body> squad) {
        var source = source(chest, excluded());
        if (source.isPresent()) {
            boolean collected = false;
            for (Body carrier : squad) {
                if (near(carrier, chest)) collected |= collect(carrier, source.get());
            }
            // An assembled formation can leave the only carrier with room out of reach.
            if (!collected) skipped.add(chest);
        }
        return pickup(squad);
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
        var feet = Reach.footingsAround(level, at, 2, 2).stream()
            .filter(cell -> !cell.equals(at.above()))
            .filter(cell -> Reach.inSight(level, cell, at))
            .sorted(Comparator.comparing((BlockPos cell) -> cell.getY() > at.getY())
                .thenComparingDouble(at::distSqr)
                .thenComparingDouble(leader::distSqr))
            .limit(8).toList();
        for (var cell : feet) {
            try {
                return Optional.of(new PointRoute(owner, squad, WorldSpaces.at(level, cell)));
            } catch (IllegalArgumentException crowded) {
                // Try another side of the container.
            }
        }
        return Optional.empty();
    }

    boolean withinReach(List<Body> squad) {
        return squad.stream().allMatch(body -> near(body, chest));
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
