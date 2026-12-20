package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.resident.api.Gait;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/** Flexible residents plan around nightfall. Fixed shifts change at the same dusk and dawn for everyone. */
final class SleepRhythm {

    static final int DAY = 24000;

    // Beds take a sleeper from about 12542 to 23459; residents keep the same night.
    static final int DUSK = 12500;
    static final int DAWN = 23500;

    // Fatigue at or above which sleep engages: a night's sleep needs a little wear, a nap by day nearly all of it.
    static final int NIGHT_HOLD = 50;
    static final int DAY_HOLD = 1000;
    static final int STILL_HOLD = Rest.SLEEPY;

    // Walks bend around buildings; a far bed never brings bedtime forward by more than three hours.
    static final double DETOUR = 1.5D;
    static final int MAX_LEAD = 3000;

    private final boolean cycles;
    private final long now;
    private final ResourceLocation shift;

    SleepRhythm(boolean cycles, long dayTime) {
        this(cycles, dayTime, LivingContent.FLEXIBLE);
    }

    private SleepRhythm(boolean cycles, long dayTime, ResourceLocation shift) {
        this.shift = shift;
        this.cycles = cycles;
        this.now = Math.floorMod(dayTime, DAY);
    }

    static SleepRhythm of(ServerLevel level, ResourceLocation shift) {
        return new SleepRhythm(!level.dimensionType().hasFixedTime()
            && level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT), level.getDayTime(), shift);
    }

    boolean scheduled() {
        return cycles && !shift.equals(LivingContent.FLEXIBLE);
    }

    boolean onDuty() {
        return !scheduled() || nightAt(0) == shift.equals(LivingContent.NIGHT_SHIFT);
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
        return cycles && night(now + lead);
    }

    /** The fatigue mark that engages sleep for a resident arriving in bed {@code lead} ticks from now. */
    int holdAt(int lead) {
        if (scheduled()) {
            return onDuty() ? Rest.SPENT : NIGHT_HOLD;
        }
        return !cycles ? STILL_HOLD : nightAt(lead) ? NIGHT_HOLD : DAY_HOLD;
    }

    /** Fixed shifts wake at handover. Flexible residents can sleep past dawn to recover. */
    int sleepTicks(int lead, int toSleepOff) {
        if (scheduled()) {
            if (onDuty()) { return toSleepOff; }
            int start = shift.equals(LivingContent.NIGHT_SHIFT) ? DUSK : DAWN;
            return Math.max(1, Math.floorMod(start - (int) now, DAY) - lead);
        }
        if (!nightAt(lead)) {
            return toSleepOff;
        }
        long arrival = Math.floorMod(now + lead, DAY);
        return (int) Math.max(toSleepOff, Math.floorMod(DAWN - arrival, DAY));
    }

    private static boolean night(long time) {
        long hour = Math.floorMod(time, DAY);
        return hour >= DUSK && hour < DAWN;
    }
}
