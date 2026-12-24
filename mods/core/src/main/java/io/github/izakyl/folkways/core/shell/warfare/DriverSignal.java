package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/** A hull's control written from its driver's seat. All of them are one place to stand, leased together. */
interface DriverSignal extends Signal {

    VehicleEntity vehicle();

    @Override
    default Optional<UUID> entityId() {
        return Optional.of(vehicle().getUUID());
    }

    @Override
    default WorldPos anchor() {
        return WorldSpaces.at(vehicle());
    }

    /** How the hull is getting on with an order of this kind to a block position. */
    default Travel toward(Vehicles.Action action, Value destination) {
        VehicleController pilot = VehicleController.of(vehicle());
        var points = pilot.currentOrder().points();
        boolean ours = pilot.currentOrder().action() == action && points.size() == 1
            && Value.blockPosition(destination).filter(points.getFirst().cell()::equals).isPresent();
        return !ours ? Travel.DROPPED : pilot.routeFinished() ? Travel.ARRIVED : Travel.UNDERWAY;
    }

    private Stances.Seat seat() {
        return new Stances.Seat(vehicle().getUUID(), 0);
    }

    @Override
    default Object leaseKey() {
        return seat();
    }

    @Override
    default Optional<Stances> stance(ServerLevel level) {
        return Optional.of(seat());
    }

    @Override
    default boolean valid(ServerLevel level) {
        VehicleEntity vehicle = vehicle();
        return vehicle.level() == level && level.getEntity(vehicle.getUUID()) == vehicle
            && !vehicle.isWreck() && !vehicle.getLocked();
    }

    @Override
    default boolean admits(Mob writer) {
        VehicleEntity vehicle = vehicle();
        // Whoever drives is whoever sits in the driver's seat for the owning colony; no one is pinned to it.
        return Bodies.of(writer).filter(body -> VehicleSeats.holds(vehicle, body, 0)
            || writer.getVehicle() != vehicle && VehicleSeats.owner(vehicle).equals(body.colonyId())
                && vehicle.getNthEntity(0) == null && WarfareVehicles.provider().mayBoard(vehicle, body, 0)).isPresent();
    }

    @Override
    default boolean enter(Mob writer) {
        return Seating.in(writer, seat()) && VehicleSeats.holds(vehicle(), writer);
    }

    @Override
    default boolean direct() {
        // A seated driver may still be taking up the crew post. Wait for it instead of calling a second driver.
        return vehicle().getNthEntity(0) == null;
    }
}
