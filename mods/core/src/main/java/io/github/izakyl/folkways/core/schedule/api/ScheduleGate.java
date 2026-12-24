package io.github.izakyl.folkways.core.schedule.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/**
 * What a resident's schedule asks of them right now. A schedule is read against a day clock: a world that keeps
 * none, and a resident no schedule covers, are left to the rules they had before.
 */
public final class ScheduleGate {

    /** What a test asks the day clock to be for one colony, whatever the world's own rule says. */
    private static final Map<UUID, Boolean> FORCED = new ConcurrentHashMap<>();

    private ScheduleGate() {
    }

    /** Whether this colony's residents are read against a day clock. */
    public static boolean cycles(Colony colony, ServerLevel level) {
        Boolean asked = colony == null ? null : FORCED.get(colony.id());
        if (asked != null) {
            return asked;
        }
        return !level.dimensionType().hasFixedTime()
            && level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    /**
     * What a test asks the day clock to be for this colony for as long as it holds, instead of moving the
     * world's own {@code doDaylightCycle} rule; null hands the colony back to the world. A test that sets it puts
     * it back, and the guard that watches a batch's shared state says so when one does not.
     *
     * <p>The answer is kept per colony rather than per world: a test world runs a whole batch side by side, and
     * one colony's answer must never be read as another's, on any thread.
     */
    public static void forceCycles(Colony colony, Boolean cycles) {
        if (cycles == null) {
            FORCED.remove(colony.id());
        } else {
            FORCED.put(colony.id(), cycles);
        }
    }

    /** What a test currently asks the day clock to be for this colony, or null when the world's own rule stands. */
    public static Boolean forcedCycles(Colony colony) {
        return colony == null ? null : FORCED.get(colony.id());
    }

    /** Every colony a test still holds an answer for; a batch that ends with any left has not put one back. */
    public static Set<UUID> forcedColonies() {
        return Set.copyOf(FORCED.keySet());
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

    /** What the resident does right now; empty when this colony keeps no day clock or no schedule covers them. */
    public static Optional<ScheduleKind> now(Colony colony, ServerLevel level, Resident resident) {
        return cycles(colony, level) ? kindAt(colony, level.getDayTime(), resident) : Optional.empty();
    }

    /** What the resident known only by their id does right now; empty when uncovered or no clock is kept. */
    public static Optional<ScheduleKind> now(Colony colony, ServerLevel level, UUID resident) {
        return colony.residents().stream().filter(entry -> entry.id().equals(resident)).findFirst()
            .flatMap(found -> now(colony, level, found));
    }

    /**
     * Whether a daily action of this class may run right now. A scheduled slot only permits its own class:
     * work in a work slot, leisure in a leisure slot, sleep in a sleep slot. A colony with no day clock, or a
     * resident no schedule covers, still permits every class as before.
     */
    public static boolean permits(Colony colony, ServerLevel level, Resident resident, ScheduleKind action) {
        return now(colony, level, resident).map(slot -> slot == action).orElse(true);
    }

    /** Whether work may be offered to this resident right now. */
    public static boolean workTime(Colony colony, ServerLevel level, Resident resident) {
        return permits(colony, level, resident, ScheduleKind.WORK);
    }

    /** Whether a leisure action may run for this resident right now. */
    public static boolean leisureTime(Colony colony, ServerLevel level, Resident resident) {
        return permits(colony, level, resident, ScheduleKind.LEISURE);
    }

    /** Whether a schedule is in force for this resident right now: a day clock and a resident it covers. */
    public static boolean applies(Colony colony, ServerLevel level, Resident resident) {
        return cycles(colony, level) && covers(resident);
    }

    /**
     * The sleep slots this resident's schedule in force holds, up to the full night of three. A resident no
     * schedule covers, or a world without a day clock, rests as before and reports a full night.
     */
    public static int sleepSlots(Colony colony, ServerLevel level, Resident resident) {
        return applies(colony, level, resident)
            ? ResidentSchedules.read(colony, level.getDayTime()).sleepSlots(resident.id())
            : ScheduleClock.MAX_SLEEP_SLOTS;
    }

    /** The sleep slots of the schedule in force for a resident known only by their id. */
    public static int sleepSlots(Colony colony, ServerLevel level, UUID resident) {
        return colony.residents().stream().filter(entry -> entry.id().equals(resident)).findFirst()
            .map(found -> sleepSlots(colony, level, found))
            .orElse(ScheduleClock.MAX_SLEEP_SLOTS);
    }

    /** How many sleep slots short of three the schedule in force leaves this resident: zero when rested. */
    public static int sleepDeficit(Colony colony, ServerLevel level, Resident resident) {
        return Math.max(0, ScheduleClock.MAX_SLEEP_SLOTS - sleepSlots(colony, level, resident));
    }

    /** The fatigue deficit of a resident known only by their id. */
    public static int sleepDeficit(Colony colony, ServerLevel level, UUID resident) {
        return Math.max(0, ScheduleClock.MAX_SLEEP_SLOTS - sleepSlots(colony, level, resident));
    }

    /** The ticks left in the sleep run the resident is in right now; empty when sleep is not asked for. */
    public static OptionalInt sleepTicksLeft(Colony colony, ServerLevel level, Resident resident) {
        if (!applies(colony, level, resident)) {
            return OptionalInt.empty();
        }
        long dayTime = level.getDayTime();
        int left = ResidentSchedules.read(colony, dayTime).sleepTicksLeft(resident.id(), dayTime);
        return left > 0 ? OptionalInt.of(left) : OptionalInt.empty();
    }
}
