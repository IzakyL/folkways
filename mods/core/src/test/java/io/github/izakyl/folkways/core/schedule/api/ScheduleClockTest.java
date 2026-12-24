package io.github.izakyl.folkways.core.schedule.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class ScheduleClockTest {

    @Test
    public void aDayIsTenSlotsOfTwoThousandFourHundredTicks() {
        assertEquals(24_000, ScheduleClock.DAY_TICKS);
        assertEquals(10, ScheduleClock.SLOTS);
        assertEquals(2400, ScheduleClock.SLOT_TICKS);
        assertEquals(ScheduleClock.DAY_TICKS, ScheduleClock.SLOTS * ScheduleClock.SLOT_TICKS);
    }

    @Test
    public void slotZeroOpensAtSixInTheMorning() {
        assertEquals(0, ScheduleClock.slotOf(0L));
        assertEquals("06:00", ScheduleClock.time(0));
        assertEquals("06:00-08:24", ScheduleClock.range(0));
    }

    @Test
    public void eachSlotEndsWhereTheNextBegins() {
        assertEquals(0, ScheduleClock.slotOf(0L));
        assertEquals(0, ScheduleClock.slotOf(2399L));
        assertEquals(1, ScheduleClock.slotOf(2400L));
        assertEquals(6, ScheduleClock.slotOf(6 * 2400L));
        assertEquals(9, ScheduleClock.slotOf(23_999L));
        assertEquals(0, ScheduleClock.slotOf(24_000L));
        assertEquals(0, ScheduleClock.slotOf(48_000L));
    }

    @Test
    public void aTimeBeforeTheDayBoundaryStaysInTheDayItFallsIn() {
        assertEquals(9, ScheduleClock.slotOf(-1L));
        assertEquals(0, ScheduleClock.slotOf(-24_000L));
    }

    @Test
    public void everySlotCanBeEditedAndASleepHasItsLimit() {
        for (int slot = 0; slot < ScheduleClock.SLOTS; slot++) {
            assertTrue(ScheduleClock.editable(slot));
        }
        assertFalse(ScheduleClock.editable(-1));
        assertFalse(ScheduleClock.editable(10));
        assertEquals(3, ScheduleClock.MAX_SLEEP_SLOTS);
    }

    @Test
    public void theSleepBlockReadsAsTheHoursItCovers() {
        assertEquals("22:48-01:12", ScheduleClock.range(7));
        assertEquals("01:12-03:36", ScheduleClock.range(8));
        assertEquals("03:36-06:00", ScheduleClock.range(9));
    }

    @Test
    public void theSlotAfterTheLastOneIsTheFirstOfTheNextDay() {
        assertEquals(1, ScheduleClock.next(0));
        assertEquals(0, ScheduleClock.next(9));
        assertTrue(ScheduleClock.next(6) == 7);
        assertTrue(ScheduleClock.editable(ScheduleClock.next(6)));
    }

    @Test
    public void absoluteSlotsCountFromDayZero() {
        assertEquals(0L, ScheduleClock.absoluteSlot(0L));
        assertEquals(0L, ScheduleClock.absoluteSlot(2399L));
        assertEquals(1L, ScheduleClock.absoluteSlot(2400L));
        assertEquals(10L, ScheduleClock.absoluteSlot(24_000L));
        assertEquals(-1L, ScheduleClock.absoluteSlot(-1L));
    }
}
