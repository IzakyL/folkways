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
    public void everyPlanHoldsThreeSlotsOfSleepInTheLastThreeSlots() {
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
    public void onlyTheFirstSevenSlotsCanBeSetAndOnlyToWorkOrLeisure() {
        SchedulePlan plan = SchedulePlan.standard();
        assertEquals("LWWWWWLSSS", plan.withSlot(0, ScheduleKind.LEISURE).slots());
        assertEquals("WWWWWWWSSS", plan.withSlot(6, ScheduleKind.WORK).slots());
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(7, ScheduleKind.LEISURE));
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(9, ScheduleKind.WORK));
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(-1, ScheduleKind.WORK));
        assertThrows(IllegalArgumentException.class, () -> plan.withSlot(0, ScheduleKind.SLEEP));
    }

    @Test
    public void aPlanThatMovesOrDropsSleepIsRefused() {
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWLLSW"));
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWLLSS"));
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWSSSL"));
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWL"));
        assertThrows(IllegalArgumentException.class,
            () -> SchedulePlan.of("bad", "", "Bad", "WWWWWWXSSS"));
    }

    @Test
    public void aSavedPlanIsPutBackIntoShapeRatherThanTrusted() {
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "WWWWWWLSSS").slots());
        assertEquals("LLLLLLLSSS", SchedulePlan.repaired("x", "", "", "LLLLLLLSSS").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "WWWWWWLLSW").slots());
        assertEquals("WWWWWWWSSS", SchedulePlan.repaired("x", "", "", "WWWWWWSSSL").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", "WWWWWWL").slots());
        assertEquals("WWWWWWLSSS", SchedulePlan.repaired("x", "", "", null).slots());
        assertEquals("WWWWWWWSSS", SchedulePlan.repaired("x", "", "", "WWWWWWXSSS").slots());
    }

    @Test
    public void aNameIsTrimmedAndKeptShort() {
        assertEquals("Mine", SchedulePlan.trimmed("  Mine  "));
        assertEquals(32, SchedulePlan.trimmed("x".repeat(80)).length());
        assertFalse(SchedulePlan.nameable("   "));
        assertTrue(SchedulePlan.nameable("a"));
    }
}
