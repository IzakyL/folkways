package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.api.CrewSelection;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

final class LauncherVehicles implements Vehicles.Provider {
    @Override
    public boolean accepts(Entity entity) {
        return entity instanceof DropPodEntity pod && pod.kind() == PodBlock.Kind.CREW
            && (pod.docked() || pod.isVehicle());
    }

    @Override
    public boolean carriesIndividual() {
        return true;
    }

    @Override
    public boolean ownsSeat(Body body) {
        return body.mob().getVehicle() instanceof DropPodEntity;
    }

    @Override
    public List<Vehicles.Seat> seats(Entity entity) {
        return List.of(new Vehicles.Seat(0, Vehicles.Role.PASSENGER, List.of(), 0,
            Optional.ofNullable(entity.getFirstPassenger()).map(Entity::getUUID)));
    }

    @Override
    public Vehicles.Capabilities capabilities(Entity entity) {
        return new Vehicles.Capabilities(true, Vehicles.Airframe.GROUND, false, List.of());
    }

    @Override
    public Optional<UUID> owner(Entity entity) {
        return ((DropPodEntity) entity).owner();
    }

    // The pod carries a single resident without replacing the squad's orders.
    Vehicles.Result board(Entity entity, Body body) {
        DropPodEntity pod = (DropPodEntity) entity;
        if (!(entity.level() instanceof ServerLevel level) || body.colonyId().isEmpty() || body.mob().isPassenger()
            || owner(entity).filter(id -> !body.colonyId().orElseThrow().equals(id)).isPresent()
            || pod.kind() != PodBlock.Kind.CREW || !pod.docked() || pod.getFirstPassenger() != null) {
            return Vehicles.Result.refused("unavailable");
        }
        if (body.mob().distanceToSqr(entity) > 4 || !body.mob().startRiding(entity, true)) {
            return Vehicles.Result.refused("destination");
        }
        UUID colony = body.colonyId().orElseThrow();
        pod.owner(colony);
        Colonies.of(level.getServer(), colony).ifPresent(c -> CrewSelection.ride(c, body.id()));
        body.mob().setTarget(null);
        return Vehicles.Result.success();
    }

    @Override
    public Vehicles.Result boardAvailable(Entity entity, Colony colony, List<Body> selected) {
        return selected.size() == 1 ? board(entity, selected.getFirst()) : Vehicles.Result.refused("no_passenger_seats");
    }

    @Override
    public Vehicles.Result leave(Entity entity, int seat) {
        if (!(entity instanceof DropPodEntity pod) || !pod.docked()) return Vehicles.Result.refused("unavailable");
        pod.disembark();
        return Vehicles.Result.success();
    }

    @Override
    public Vehicles.Result order(Entity entity, Vehicles.Order order) {
        return Vehicles.Result.refused("unsupported");
    }

    @Override
    public Vehicles.Result selectWeapon(Entity entity, int seat, int index) {
        return Vehicles.Result.refused("unsupported");
    }

    @Override
    public Vehicles.Status status(Entity entity) {
        return new Vehicles.Status(1, 1, 0, 0, Map.of("drop_pod",
            entity.getFirstPassenger() != null ? 1 : 0),
            "combat.vehicle.drop_pod_ready");
    }
}
