package io.github.izakyl.folkways.core.schedule.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/**
 * What a resident's schedule asks of them right now. A schedule is read against a day clock: a world that keeps
 * none, and a resident no schedule covers, are left to the rules they had before.
 */
public final class ScheduleGate {

    private ScheduleGate() {
    }

    /** Whether this level keeps a day clock a schedule can be read against. */
    public static boolean cycles(ServerLevel level) {
        return !level.dimensionType().hasFixedTime()
            && level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    /** Whether a schedule is kept for this resident: the human work residents, and nobody else. */
    public static boolean covers(Resident resident) {
        return resident != null
            && ResidentKinds.of(resident.kind()).map(ResidentKind::workDefaults).orElse(false);
    }

    /** What the resident does in the slot a day time falls in; empty when no schedule covers them. */
    public static Optional<ScheduleKind> kindAt(Colony colony, long dayTime, Resident resident) {
        return covers(resident)
            ? Optional.of(ResidentSchedules.read(colony, dayTime).kindAt(resident.id(), dayTime))
            : Optional.empty();
    }

    /** What the resident does right now; empty when this level keeps no day clock or no schedule covers them. */
    public static Optional<ScheduleKind> now(Colony colony, ServerLevel level, Resident resident) {
        return cycles(level) ? kindAt(colony, level.getDayTime(), resident) : Optional.empty();
    }

    /** Whether work may be offered to this resident right now. */
    public static boolean workTime(Colony colony, ServerLevel level, Resident resident) {
        return now(colony, level, resident).map(kind -> kind == ScheduleKind.WORK).orElse(true);
    }
}
