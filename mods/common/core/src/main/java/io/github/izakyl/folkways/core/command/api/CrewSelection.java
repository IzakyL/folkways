package io.github.izakyl.folkways.core.command.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.world.entity.Entity;

/** Hands residents from direct command to a vehicle: crew leave their squad, embarked squads stay squads. */
public final class CrewSelection {
    private CrewSelection() {
    }

    public static boolean commanded(Colony colony, UUID resident) {
        return CombatSelectionOwnership.of(colony).reserved(resident)
            || ResidentCommands.of(colony).current(resident).isPresent();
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

    /** Each passenger holds at their own landing site as soon as they disembark. */
    public static void landed(Colony colony, UUID resident, UUID vehicle) {
        UnitGroups.of(colony).landed(resident, vehicle);
    }

    /** Whether the resident rides with a squad embarked on the vehicle. */
    public static boolean embarked(Colony colony, UUID resident, UUID vehicle) {
        return UnitGroups.of(colony).ofResident(resident).filter(group -> group.vehicles().contains(vehicle)).isPresent();
    }

    /** The members of every squad embarked on the vehicle. */
    public static Set<UUID> aboard(Colony colony, UUID vehicle) {
        return UnitGroups.of(colony).aboard(vehicle).stream().flatMap(squad -> squad.members().stream())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Passengers hold where they disembarked and retain their squad membership. */
    public static void disembarked(Colony colony, UUID vehicle) {
        UnitGroups.of(colony).aboard(vehicle).forEach(UnitGroups.of(colony)::disembarked);
    }

    /**
     * Tells squads that a transfer is setting these residents down near a place, in any dimension. Call it before the
     * trip, or once they are there. Each holds near the place, or where it lands if the place cannot be reached, and
     * stays in its squad. No vehicle provider is needed, and residents without a squad are left alone.
     *
     * <p>A squad member that changes dimension without this call holds where it appears.
     */
    public static void arriving(Colony colony, Collection<UUID> residents, WorldPos destination) {
        UnitGroups.of(colony).arriving(residents, destination);
    }

    private static void release(Colony colony, UUID resident) {
        CombatSelectionOwnership.of(colony).releaseResident(resident);
        ResidentCommands.of(colony).current(resident).ifPresent(order -> order.close());
    }
}
