package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.api.CrewSelection;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

final class LauncherVehicles implements Vehicles.Provider {
    @Override
    public boolean accepts(Entity entity) {
        return entity instanceof DropPodEntity pod && pod.docked();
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
        return new Vehicles.Capabilities(true, Vehicles.Airframe.GROUND, false, List.of(Vehicles.Action.MOVE));
    }

    @Override
    public Optional<UUID> owner(Entity entity) {
        return ((DropPodEntity) entity).owner();
    }

    @Override
    public Vehicles.Result board(Entity entity, Body body, int seat) {
        DropPodEntity pod = (DropPodEntity) entity;
        if (seat != 0 || !(entity.level() instanceof ServerLevel level) || body.colonyId().isEmpty()
            || owner(entity).filter(id -> !body.colonyId().orElseThrow().equals(id)).isPresent()
            || pod.launcher().filter(LauncherBlockEntity::loaded).isEmpty()) {
            return Vehicles.Result.refused("unavailable");
        }
        if (body.mob().distanceToSqr(entity) > 4 || !body.mob().startRiding(entity, true)) {
            return Vehicles.Result.refused("destination");
        }
        UUID colony = body.colonyId().orElseThrow();
        pod.owner(colony);
        Colonies.of(level.getServer(), colony).ifPresent(c -> CrewSelection.board(c, body.id(), true));
        body.mob().setTarget(null);
        return Vehicles.Result.success();
    }

    @Override
    public Vehicles.Result boardAvailable(Entity entity, Colony colony, List<Body> selected) {
        return selected.size() == 1 ? board(entity, selected.getFirst(), 0) : Vehicles.Result.refused("no_passenger_seats");
    }

    @Override
    public Vehicles.Result leave(Entity entity, int seat) {
        if (!(entity instanceof DropPodEntity pod) || !pod.docked()) return Vehicles.Result.refused("unavailable");
        entity.ejectPassengers();
        return Vehicles.Result.success();
    }

    @Override
    public Vehicles.Result order(Entity entity, Vehicles.Order order) {
        if (order.action() != Vehicles.Action.MOVE || order.points().isEmpty()) return Vehicles.Result.refused("unsupported");
        return WorldSpaces.world(entity.level(), order.points().getFirst()).flatMap(target ->
            ((DropPodEntity) entity).launcher().map(block -> block.launch(target, new PodPayload.Crew())))
            .orElseGet(() -> Vehicles.Result.refused("destination"));
    }

    @Override
    public Vehicles.Result selectWeapon(Entity entity, int seat, int index) {
        return Vehicles.Result.refused("unsupported");
    }

    @Override
    public Vehicles.Status status(Entity entity) {
        return new Vehicles.Status(1, 1, 0, 0, Map.of("drop_pod",
            ((DropPodEntity) entity).launcher().filter(LauncherBlockEntity::loaded).isPresent() ? 1 : 0),
            "combat.vehicle.drop_pod_ready");
    }
}
