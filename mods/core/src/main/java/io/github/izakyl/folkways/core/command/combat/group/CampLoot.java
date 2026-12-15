package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.combat.api.CampSites;
import io.github.izakyl.folkways.core.combat.api.SupplyCrate;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** A transient sequence of guard moves. Loot lives in real packs even if the order is interrupted. */
final class CampLoot {
    private record Load(UUID resident, int slot, ItemStack stack) {
    }

    private record Store(BlockPos position, WorldPos hold, UUID crate) {
    }

    private final UnitGroups owner;
    private final ServerLevel level;
    private final BlockPos origin;
    private final List<Load> loads = new ArrayList<>();
    private BlockPos chest;
    private Store destination;

    CampLoot(UnitGroups owner, Body leader) {
        this.owner = owner;
        level = (ServerLevel) leader.mob().level();
        origin = leader.mob().blockPosition();
    }

    Optional<PointRoute> pickup(List<Body> squad) {
        var here = squad.getFirst().mob().blockPosition();
        var chests = CampSites.chests(level, origin).stream().sorted(Comparator.comparingDouble(here::distSqr));
        for (var pos : chests.toList()) {
            var source = source(pos);
            if (source.isEmpty() || Containers.known(source.get()) && source.get().isEmpty()) continue;
            var route = approach(squad, pos);
            if (route.isPresent()) {
                chest = pos;
                return route;
            }
        }
        return Optional.empty();
    }

    /** Only the camp's own slots, even if a player has paired another chest with this one. */
    private Optional<Container> source(BlockPos pos) {
        return Containers.blockEntity(level, pos).filter(Container.class::isInstance).map(Container.class::cast);
    }

    Optional<PointRoute> arrived(List<Body> squad) {
        if (destination == null) {
            var source = source(chest);
            if (source.isEmpty() || !CampSites.chests(level, origin).contains(chest)) return Optional.empty();
            var next = delivery(squad);
            if (next.isEmpty()) return Optional.empty();
            for (Body carrier : squad) {
                if (near(carrier, chest)) collect(carrier, source.get());
            }
            return loads.isEmpty() ? Optional.empty() : next;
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
        var sources = CampSites.chests(level, origin);
        var registered = owner.colony.storesIn(level.dimension());
        for (var hold : cargoHolds()) {
            if (registered.contains(hold)) continue;
            WorldSpaces.world(level, hold).map(BlockPos::containing)
                .filter(pos -> pos.closerThan(chest, 96))
                .ifPresent(pos -> stores.add(new Store(pos, hold, null)));
        }
        for (var hold : registered) {
            WorldSpaces.world(level, hold).map(BlockPos::containing)
                .filter(pos -> !sources.contains(pos) && pos.closerThan(chest, 96)
                    && owner.colony.store(level, hold).isPresent())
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
        var feet = Reach.footingsAround(level, at, 2, 2).stream()
            .filter(cell -> Reach.inSight(level, cell, at))
            .sorted(Comparator.comparingDouble(at::distSqr)).limit(8).toList();
        for (var cell : feet) {
            try {
                return Optional.of(new PointRoute(owner, squad, List.of(WorldSpaces.at(level, cell)), -1, false, true));
            } catch (IllegalArgumentException crowded) {
                // Try another side of the container.
            }
        }
        return Optional.empty();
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
