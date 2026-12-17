package io.github.izakyl.folkways.core.command.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Hands residents from direct command to a vehicle: crew leave their squad, embarked squads stay squads. */
public final class CrewSelection {
    private CrewSelection() {
    }

    public static boolean commanded(Colony colony, UUID resident) {
        return CombatSelectionOwnership.of(colony).reserved(resident)
            || ResidentCommands.of(colony).current(resident).isPresent();
    }

    public static void trackVehicle(Colony colony, ServerPlayer player, Entity vehicle, Vehicles.Order order) {
        CombatSelectionOwnership.of(colony).trackVehicle(player, vehicle, order);
    }

    /** A resident taking a seat on its own leaves direct command and any squad. */
    public static void board(Colony colony, UUID resident) {
        release(colony, resident);
        UnitGroups.of(colony).ofResident(resident).ifPresent(group -> group.remove(resident));
    }

    /** Boarding redirects selection to the vehicle. Leave squad orders in place for disembarkation. */
    public static void ride(Colony colony, UUID resident) {
        if (UnitGroups.of(colony).ofResident(resident).isPresent()) {
            CombatSelectionOwnership.of(colony).passenger(resident);
        } else {
            release(colony, resident);
        }
    }

    /** The selected residents ride as one squad, kept and remembered as aboard the vehicle. */
    public static void embark(Colony colony, List<Body> squad, Entity vehicle) {
        squad.forEach(body -> release(colony, body.id()));
        UnitGroups.of(colony).embark(squad, vehicle.getUUID());
    }

    /** A single-seat launcher takes one member along without splitting their squad. */
    public static void launch(Colony colony, UUID resident, UUID vehicle) {
        UnitGroups.of(colony).launch(resident, vehicle);
    }

    /** Only the final pod to release its passenger starts a new deployment. */
    public static void landed(Colony colony, UUID vehicle, WorldPos centre, Vec3 front) {
        UnitGroups.of(colony).landed(vehicle, centre, front);
    }

    /** Whether the resident rides with a squad embarked on the vehicle. */
    public static boolean embarked(Colony colony, UUID resident, UUID vehicle) {
        return UnitGroups.of(colony).ofResident(resident).filter(group -> group.vehicles().contains(vehicle)).isPresent();
    }

    public static List<UnitGroup> aboard(Colony colony, UUID vehicle) {
        return UnitGroups.of(colony).aboard(vehicle);
    }

    /** The squad is on its feet again around the centre, facing front, in the formation it boarded in. */
    public static void disembarked(Colony colony, UnitGroup squad, WorldPos centre, Vec3 front) {
        UnitGroups.of(colony).disembarked(squad, centre, front);
    }

    private static void release(Colony colony, UUID resident) {
        CombatSelectionOwnership.of(colony).releaseResident(resident);
        ResidentCommands.of(colony).current(resident).ifPresent(order -> order.close());
    }
}
