package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.Crew;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;

/**
 * A hull's crew: its crew seats, filled by the nearest residents who may crew it. It stands idle at rest on the ground
 * with no order to carry out, and the release flag stays on the hull as {@link Vehicles#RELEASE_IDLE}.
 */
record VehicleCrew(VehicleEntity vehicle, Colony colony) implements Crew {

    @Override
    public int posts(ServerLevel level) {
        return WarfareVehicles.provider().crewSeats(vehicle).size();
    }

    @Override
    public int staffed(ServerLevel level) {
        return (int) WarfareVehicles.provider().seats(vehicle).stream()
            .filter(seat -> seat.role() != Vehicles.Role.PASSENGER && seat.occupant().isPresent()).count();
    }

    @Override
    public Optional<String> board(ServerLevel level) {
        return refusal(WarfareVehicles.provider().boardAvailable(vehicle, colony, List.of()));
    }

    /** Everyone aboard gets out, as the vehicle card's disembark does. */
    @Override
    public Optional<String> leave(ServerLevel level) {
        return refusal(WarfareVehicles.provider().leave(vehicle, -1));
    }

    @Override
    public boolean idle(ServerLevel level) {
        VehicleController pilot = VehicleController.of(vehicle);
        boolean ordered = pilot.currentOrder().action() != Vehicles.Action.STOP
            && !(pilot.routeFinished() && pilot.holding() && pilot.target().isEmpty());
        return !ordered && !pilot.justOrdered() && VehicleController.atRest(vehicle) && !pilot.inFlightManeuver();
    }

    @Override
    public boolean releaseIdle() {
        return PersistentTags.get(vehicle).getBoolean(Vehicles.RELEASE_IDLE);
    }

    @Override
    public void releaseIdle(boolean on) {
        if (on) {
            PersistentTags.get(vehicle).putBoolean(Vehicles.RELEASE_IDLE, true);
        } else {
            PersistentTags.get(vehicle).remove(Vehicles.RELEASE_IDLE);
        }
    }

    private static Optional<String> refusal(Vehicles.Result result) {
        return result.accepted() ? Optional.empty() : Optional.of(result.key());
    }
}
