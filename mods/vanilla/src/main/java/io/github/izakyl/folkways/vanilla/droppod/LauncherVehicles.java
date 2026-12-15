package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.api.CrewSelection;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.Realm;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

final class LauncherVehicles implements Vehicles.Launchable {
    @Override
    public boolean accepts(Entity entity) {
        return entity instanceof DropPodEntity pod && pod.kind() == PodBlock.Kind.CREW
            && (pod.docked() || pod.isVehicle());
    }

    @Override
    public Optional<Signal> launcher(Entity vehicle, Colony colony) {
        DropPodEntity pod = (DropPodEntity) vehicle;
        if (!(vehicle.level() instanceof ServerLevel level) || !pod.docked() || !pod.isVehicle()
            || pod.owner().filter(colony.id()::equals).isEmpty()) return Optional.empty();
        return pod.anchor().filter(at -> at.realm() instanceof Realm.Frame && at.in(level))
            .filter(at -> level.hasChunkAt(at.block(level)))
            .filter(at -> Facilities.colonyAt(level, at).map(colony.id()::equals).orElse(true))
            .flatMap(at -> Controls.signal(level, at, "fire"))
            .filter(signal -> signal instanceof GateControl fire && fire.gate().loaded()
                && !fire.gate().blocked() && fire.gate().pod().orElse(null) == pod);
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
