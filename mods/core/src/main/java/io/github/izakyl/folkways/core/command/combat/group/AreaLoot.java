package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.combat.api.SupplyCrate;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.Ports;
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
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/** A transient sequence of guard moves. Loot lives in real packs even if the order is interrupted. */
final class AreaLoot {
    private record Load(UUID resident, int slot, ItemStack stack) {
    }

    private record Store(BlockPos position, WorldPos hold, UUID crate) {
    }

    private final UnitGroups owner;
    private final ServerLevel level;
    private final BoundingBox area;
    private final List<Load> loads = new ArrayList<>();
    private BlockPos chest;
    private Store destination;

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
            if (source(pos, excluded).isEmpty()) continue;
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
        if (!(entity instanceof Container box) || entity instanceof SupplyCrate || protectedAt(pos, excluded)) {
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
        if (destination == null) {
            var source = source(chest, excluded());
            if (source.isEmpty()) return pickup(squad);
            var next = delivery(squad);
            if (next.isEmpty()) return Optional.empty();
            for (Body carrier : squad) {
                if (near(carrier, chest)) collect(carrier, source.get());
            }
            if (!loads.isEmpty()) return next;
            destination = null;
            return source.get().isEmpty() ? pickup(squad) : Optional.empty();
        }
        unload(squad);
        if (!loads.isEmpty()) return Optional.empty();
        destination = null;
        return pickup(squad);
    }

    private List<WorldPos> cargoHolds() {
        return Buildings.all(owner.colony).stream()
            .flatMap(building -> building.marks().cells().getOrDefault("label:cargo_hold", List.of()).stream()
                .map(building.anchor()::at))
            .filter(at -> Controls.signal(level, at, "hold").isPresent() && Ports.itemAt(level, at).isPresent())
            .toList();
    }

    private Optional<PointRoute> delivery(List<Body> squad) {
        var stores = new ArrayList<Store>();
        var registered = owner.colony.storesIn(level.dimension());
        for (var hold : cargoHolds()) {
            if (registered.contains(hold)) continue;
            WorldSpaces.world(level, hold).map(BlockPos::containing)
                .filter(pos -> pos.closerThan(chest, 96))
                .ifPresent(pos -> stores.add(new Store(pos, hold, null)));
        }
        for (var hold : registered) {
            WorldSpaces.world(level, hold).map(BlockPos::containing)
                .filter(pos -> pos.closerThan(chest, 96) && owner.colony.store(level, hold).isPresent())
                .ifPresent(pos -> stores.add(new Store(pos, hold, null)));
        }
        for (var entity : level.getEntities((Entity) null, new AABB(chest).inflate(96),
                entity -> entity instanceof SupplyCrate crate && crate.crate(owner.colony.id()).isPresent())) {
            stores.add(new Store(entity.blockPosition(), null, entity.getUUID()));
        }
        stores.sort(Comparator.comparingDouble(store -> chest.distSqr(store.position())));
        for (Store store : stores) {
            var route = approach(squad, store.position());
            if (route.isPresent()) {
                destination = store;
                return route;
            }
        }
        return Optional.empty();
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
                return Optional.of(new PointRoute(owner, squad, List.of(WorldSpaces.at(level, cell)), -1, false, true));
            } catch (IllegalArgumentException crowded) {
                // Try another side of the container.
            }
        }
        return Optional.empty();
    }

    boolean withinReach(List<Body> squad) {
        var target = destination == null ? chest : destination.position();
        return squad.stream().allMatch(body -> near(body, target));
    }

    private boolean near(Body body, BlockPos at) {
        if (body.mob().level() != level) return false;
        var feet = body.mob().blockPosition();
        return Reach.withinReach(feet, at) && Reach.inSight(level, feet, at);
    }

    /** Use empty pack cells so the order can never deposit the squad's own provisions. */
    private void collect(Body body, Container source) {
        var pack = body.pack();
        int slot = 0;
        for (int index = 0; index < source.getContainerSize(); index++) {
            var stack = source.getItem(index);
            if (stack.isEmpty()) continue;
            while (slot < pack.ownCells() && !pack.getItem(slot).isEmpty()) slot++;
            if (slot >= pack.ownCells()) return;
            var moved = source.removeItem(index, pack.slotLimit(slot, stack));
            if (moved.isEmpty()) continue;
            pack.setItem(slot, moved);
            loads.add(new Load(body.id(), slot++, moved.copy()));
            source.setChanged();
        }
    }

    private void unload(List<Body> squad) {
        boolean cargo = destination.hold() != null && !owner.colony.storesIn(level.dimension()).contains(destination.hold());
        if (cargo && !cargoHolds().contains(destination.hold())) return;
        for (var carrier : squad) {
            var pack = carrier.pack();
            loads.removeIf(load -> {
                if (!load.resident().equals(carrier.id())) return false;
                if (load.slot() >= pack.ownCells()) return true;
                ItemStack stack = pack.getItem(load.slot());
                if (!ItemStack.isSameItemSameComponents(stack, load.stack())) return true;
                ItemStack offered = stack.copyWithCount(Math.min(stack.getCount(), load.stack().getCount()));
                int accepted = deposit(carrier, offered, cargo);
                if (accepted > 0) pack.removeItem(load.slot(), accepted);
                return accepted == offered.getCount();
            });
        }
    }

    private int deposit(Body carrier, ItemStack stack, boolean cargo) {
        if (destination.hold() != null) {
            var hold = destination.hold();
            if (WorldSpaces.world(level, hold).filter(at -> near(carrier, BlockPos.containing(at))).isEmpty()) return 0;
            if (cargo) {
                return Ports.itemAt(level, hold)
                    .map(port -> port.deposit(level, carrier.mob(), stack, false).getCount()).orElse(0);
            }
            return owner.colony.store(level, hold).map(box -> stack.getCount() - Containers.insert(box, stack).getCount())
                .orElse(0);
        }
        var entity = level.getEntity(destination.crate());
        if (!(entity instanceof SupplyCrate crate) || !near(carrier, entity.blockPosition())) return 0;
        return crate.crate(owner.colony.id())
            .map(box -> stack.getCount() - Containers.insert(box, stack).getCount()).orElse(0);
    }
}
