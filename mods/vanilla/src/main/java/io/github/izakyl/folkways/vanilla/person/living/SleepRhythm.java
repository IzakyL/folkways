package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import net.minecraft.server.level.ServerLevel;

/**
 * The fallback rhythm for a resident no schedule covers: flexible residents plan around nightfall, fixed hours
 * anchor sleep to the off-duty hours before the next start of work. A world that keeps no day clock is read on the
 * world's own age, so a stopped clock still lets its residents keep days and nights.
 */
final class SleepRhythm {

    static final int DAY = 24000;

    // Beds take a sleeper from about 12542 to 23459; residents keep the same night.
    static final int DUSK = 12500;
    static final int DAWN = 23500;

    // Walks bend around buildings; a far bed never brings bedtime forward by more than three hours.
    static final double DETOUR = 1.5D;
    static final int MAX_LEAD = 3000;

    private final boolean cycles;
    private final long now;
    private final WorkingHours shift;

    SleepRhythm(boolean cycles, long dayTime) {
        this(cycles, dayTime, WorkingHours.FLEXIBLE);
    }

    private SleepRhythm(boolean cycles, long clock, WorkingHours shift) {
        this.shift = shift;
        this.cycles = cycles;
        this.now = Math.floorMod(clock, DAY);
    }

    static SleepRhythm of(Colony colony, ServerLevel level, WorkingHours shift) {
        boolean cycles = ScheduleGate.cycles(colony, level);
        long clock = cycles ? level.getDayTime() : level.getGameTime();
        return new SleepRhythm(cycles, clock, shift);
    }

    boolean scheduled() {
        return shift.fixed();
    }

    boolean onDuty() {
        return !scheduled() || shift.contains(now);
    }

    boolean cycles() {
        return cycles;
    }

    long now() {
        return now;
    }

    static int lead(double blocks) {
        return Math.min(MAX_LEAD, Gait.ticksToWalk(blocks * DETOUR));
    }

    boolean nightAt(int lead) {
        return night(now + lead);
    }

    /** Whether the fallback asks for sleep now: off duty on fixed hours, or night for flexible residents. */
    boolean sleepDue(int lead) {
        return scheduled() ? !onDuty() : nightAt(lead);
    }

    /** How long the bedtime that arrives in {@code lead} ticks lasts: to the shift's start, or to dawn. */
    int sleepTicks(int lead) {
        if (scheduled()) {
            if (onDuty()) {
                return 1;
            }
            return Math.max(1, Math.floorMod(shift.start() - (int) now, DAY) - lead);
        }
        long arrival = Math.floorMod(now + lead, DAY);
        return (int) Math.max(1L, Math.floorMod(DAWN - arrival, DAY));
    }

    private static boolean night(long time) {
        long hour = Math.floorMod(time, DAY);
        return hour >= DUSK && hour < DAWN;
    }
}
