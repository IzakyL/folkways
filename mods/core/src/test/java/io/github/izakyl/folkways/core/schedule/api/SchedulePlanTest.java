package io.github.izakyl.folkways.core.schedule.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SchedulePlanTest {

    @Test
    public void theTwoBuiltInPlansAreTheDaysTheDesignNames() {
        assertEquals("WWWWWWLSSS", SchedulePlan.standard().slots());
        assertEquals("WWWWWLLSSS", SchedulePlan.balanced().slots());
        assertEquals(6, SchedulePlan.standard().count(ScheduleKind.WORK));
        assertEquals(1, SchedulePlan.standard().count(ScheduleKind.LEISURE));
        assertEquals(5, SchedulePlan.balanced().count(ScheduleKind.WORK));
        assertEquals(2, SchedulePlan.balanced().count(ScheduleKind.LEISURE));
    }

    @Test
    public void everyDefaultPlanHoldsThreeSlotsOfSleepInTheLastThreeSlots() {
        for (SchedulePlan plan : new SchedulePlan[]{SchedulePlan.standard(), SchedulePlan.balanced(),
            SchedulePlan.named("mine", "Mine")}) {
            assertEquals(10, plan.slots().length());
            assertEquals(3, plan.count(ScheduleKind.SLEEP));
            for (int slot = 7; slot < 10; slot++) {
                assertEquals(ScheduleKind.SLEEP, plan.kind(slot));
            }
        }
    }

    @Test
    public void aPlanWithoutAnyWorkIsAsValidAsAnyOther() {
        SchedulePlan idle = SchedulePlan.of("idle", "", "Idle", "LLLLLLLSSS");
        assertEquals(0, idle.count(ScheduleKind.WORK));
        assertEquals(7, idle.count(ScheduleKind.LEISURE));
        assertEquals(3, idle.count(ScheduleKind.SLEEP));
    }

    @Test
    public void aPlanWithoutAnySleepIsAsValidAsAnyOther() {
        SchedulePlan rested = SchedulePlan.of("rested", "", "Rested", "WWWWWWWWWW");
        assertEquals(0, rested.count(ScheduleKind.SLEEP));
        assertEquals(0, SchedulePlan.sleepCount(rested.slots()));
        assertEquals(2, SchedulePlan.sleepCount("SSWWWWWWWW"));
    }

    @Test
    public void anySlotCanBeSetSoLongAsSleepStaysOneRunOfAtMostThree() {
        SchedulePlan plan = SchedulePlan.standard();
        assertEquals("LWWWWWLSSS", plan.withSlot(0, ScheduleKind.LEISURE).slots());
        assertEquals("WWWWWWWSSS", plan.withSlot(6, ScheduleKind.WORK).slots());
        assertEquals("WWWWWWLLSS", plan.withSlot(7, ScheduleKind.LEISURE).slots());
        assertEquals("WWWWWWLSSW", plan.withSlot(9, ScheduleKind.WORK).slots());
        SchedulePlan morning = SchedulePlan.of("morning", "", "Morning", "SSSWWWWWWW");
        assertEquals("LSSWWWWWWW", morning.withSlot(0, ScheduleKind.LEISURE).slots());
        assertEquals("SSSWWWWWWL", morning.withSlot(9, ScheduleKind.LEISURE).slots());
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(-1, ScheduleKind.WORK));
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(10, ScheduleKind.WORK));
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(0, null));
    }

    @Test
    public void aPlanWhoseSleepIsSplitOrTooLongIsRefused() {
        assertEquals(ScheduleState.REFUSED_SLEEP_CONTIGUOUS,
            assertThrows(IllegalArgumentException.class, () -> SchedulePlan.of("bad", "", "Bad", "SWWWWSSWWW"))
                .getMessage());
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT,
            assertThrows(IllegalArgumentException.class, () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWSSSS"))
                .getMessage());
        assertEquals(ScheduleState.REFUSED_SLEEP_CONTIGUOUS,
            assertThrows(IllegalArgumentException.class, () -> SchedulePlan.of("bad", "", "Bad", "SWWWWWSSWW"))
                .getMessage());
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT,
            assertThrows(IllegalArgumentException.class,
                () -> SchedulePlan.of("morning", "", "Morning", "SSSWWWWWWW").withSlot(3, ScheduleKind.SLEEP))
                .getMessage());
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWL"));
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWXSSS"));
    }

    @Test
    public void sleepMaySitAnywhereSoLongAsItIsOneUnbrokenRun() {
        assertEquals("SSWWWWWWWW", SchedulePlan.of("early", "", "Early", "SSWWWWWWWW").slots());
        assertEquals("WWWWWSSSWW", SchedulePlan.of("middle", "", "Middle", "WWWWWSSSWW").slots());
        assertEquals("WWWWWWWSSS", SchedulePlan.of("late", "", "Late", "WWWWWWWSSS").slots());
        assertEquals("WWWWWWWWWW", SchedulePlan.of("none", "", "None", "WWWWWWWWWW").slots());
    }

    @Test
    public void sleepMayWrapFromTheLastSlotToTheFirst() {
        assertEquals("", SchedulePlan.sleepRefusal("SWWWWWWWWS"));
        assertEquals("", SchedulePlan.sleepRefusal("SSWWWWWWWS"));
        assertEquals("SSWWWWWWWS", SchedulePlan.of("wrap", "", "Wrap", "SSWWWWWWWS").slots());
        assertEquals("SWWWWWWWWS", SchedulePlan.of("wrap", "", "Wrap", "SSWWWWWWWS").withSlot(1, ScheduleKind.WORK).slots());
        assertEquals("SSWWWWWWWS", SchedulePlan.repaired("x", "", "", "SSWWWWWWWS").slots());
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT, SchedulePlan.sleepRefusal("SSSWWWWWWS"));
        assertEquals(ScheduleState.REFUSED_SLEEP_CONTIGUOUS, SchedulePlan.sleepRefusal("SWSWWWWWWS"));
    }

    @Test
    public void aSavedPlanIsPutBackIntoShapeRatherThanTrusted() {
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "WWWWWWLSSS").slots());
        assertEquals("LLLLLLLSSS", SchedulePlan.repaired("x", "", "", "LLLLLLLSSS").slots());
        assertEquals("SSWWWWWWWW", SchedulePlan.repaired("x", "", "", "SSWWWWWWWW").slots());
        assertEquals("WWWWWWSSSL", SchedulePlan.repaired("x", "", "", "WWWWWWSSSL").slots());
        assertEquals("WWWWWWLLSW", SchedulePlan.repaired("x", "", "", "WWWWWWLLSW").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "SWWWWSSWWW").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "WWWWWWSSSS").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "WWWWWWL").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", null).slots());
        assertEquals("WWWWWWWSSS", SchedulePlan.repaired("x", "", "", "WWWWWWXSSS").slots());
        assertEquals("WWWWWWWWWW", SchedulePlan.repaired("x", "", "", "QQQQQQQQQQ").slots());
    }

    @Test
    public void aNameIsTrimmedAndKeptShort() {
        assertEquals("Mine", SchedulePlan.trimmed("  Mine  "));
        assertEquals(32, SchedulePlan.trimmed("x".repeat(80)).length());
        assertFalse(SchedulePlan.nameable("   "));
        assertTrue(SchedulePlan.nameable("a"));
    }
}
