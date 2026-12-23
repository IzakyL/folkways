package io.github.izakyl.folkways.core.schedule.api;

import java.util.Locale;

/**
 * A day cut into ten equal slots. Day tick 0 is six in the morning, so slot 0 opens at 06:00 and slot 9 closes on
 * the 06:00 day boundary. Nothing here keeps a calendar: a schedule is one day, repeated every day. Sleep may sit
 * in any slot, so long as it is one unbroken run around the day of at most three slots.
 */
public final class ScheduleClock {

    public static final int DAY_TICKS = 24_000;
    public static final int SLOTS = 10;
    public static final int SLOT_TICKS = DAY_TICKS / SLOTS;
    /** The most sleep a day can hold; a shorter night leaves a fatigue deficit. */
    public static final int MAX_SLEEP_SLOTS = 3;
    public static final int LAST_SLOT = SLOTS - 1;

    private ScheduleClock() {
    }

    /** The slot a day time falls in, 0 to 9; day tick 0, six in the morning, is slot 0. */
    public static int slotOf(long dayTime) {
        return (int) (Math.floorMod(dayTime, (long) DAY_TICKS) / SLOT_TICKS);
    }

    /** The slot counted from day zero, so a change can be told to take over at a boundary. */
    public static long absoluteSlot(long dayTime) {
        return Math.floorDiv(dayTime, (long) SLOT_TICKS);
    }

    public static int tickOf(int slot) {
        return slot * SLOT_TICKS;
    }

    /** Every slot of the day may be given a kind of its own. */
    public static boolean editable(int slot) {
        return slot >= 0 && slot < SLOTS;
    }

    /** The slot after this one; slot 9 is followed by slot 0 of the next day. */
    public static int next(int slot) {
        return Math.floorMod(slot + 1, SLOTS);
    }

    /** The time of day on a midnight-to-midnight clock, as {@code HH:mm}; day tick 0 reads 06:00. */
    public static String time(int tick) {
        int clock = Math.floorMod(tick + DAY_TICKS / 4, DAY_TICKS);
        return String.format(Locale.ROOT, "%02d:%02d", clock / 1000, clock % 1000 * 60 / 1000);
    }

    /** The slot's hours, as {@code 06:00-08:24}. */
    public static String range(int slot) {
        return time(tickOf(slot)) + "-" + time(tickOf(slot + 1));
    }
}
