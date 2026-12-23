package io.github.izakyl.folkways.core.schedule.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

public final class ResidentSchedulesTest {

    private static final UUID RESIDENT = UUID.randomUUID();
    private static final long IN_SLOT_THREE = 3 * 2400L + 100;
    private static final long SLOT_FOUR = 4 * 2400L;

    @Test
    public void anEditLeavesTheSlotItWasMadeInAlone() {
        CompoundTag kept = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 3, ScheduleKind.LEISURE));
        assertEquals(ScheduleKind.WORK, inForce(kept, IN_SLOT_THREE, 3));
        assertEquals(ScheduleKind.WORK, inForce(kept, SLOT_FOUR - 1, 3));
    }

    @Test
    public void anEditTakesOverAtTheNextSlotBoundary() {
        CompoundTag kept = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 3, ScheduleKind.LEISURE));
        assertEquals(ScheduleKind.LEISURE, inForce(kept, SLOT_FOUR, 3));
        assertEquals(ScheduleKind.LEISURE, inForce(kept, SLOT_FOUR + 2399, 3));
        assertEquals(ScheduleKind.LEISURE, inForce(kept, SLOT_FOUR + 2400, 3));
        assertEquals(ScheduleKind.WORK, inForce(kept, SLOT_FOUR, 5));
    }

    @Test
    public void anEditToALaterSlotTakesOverAtTheNextBoundaryToo() {
        CompoundTag kept = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 5, ScheduleKind.LEISURE));
        assertEquals(ScheduleKind.WORK, inForce(kept, IN_SLOT_THREE, 5));
        assertEquals(ScheduleKind.LEISURE, inForce(kept, SLOT_FOUR, 5));
    }

    @Test
    public void editsMadeWithinOneSlotPileUpOnEachOther() {
        CompoundTag first = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 3, ScheduleKind.LEISURE));
        CompoundTag second = edit(first, IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 4, ScheduleKind.LEISURE));
        assertEquals(ScheduleKind.LEISURE, inForce(second, SLOT_FOUR, 3));
        assertEquals(ScheduleKind.LEISURE, inForce(second, SLOT_FOUR, 4));
        assertEquals(ScheduleKind.WORK, inForce(second, IN_SLOT_THREE, 3));
        assertEquals(ScheduleKind.WORK, inForce(second, IN_SLOT_THREE, 4));
    }

    @Test
    public void anEditAfterABoundaryStartsFromWhatTookOver() {
        CompoundTag first = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 3, ScheduleKind.LEISURE));
        long later = 5 * 2400L + 10;
        CompoundTag second = edit(first, later,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 5, ScheduleKind.LEISURE));
        assertEquals(ScheduleKind.LEISURE, inForce(second, later, 3));
        assertEquals(ScheduleKind.WORK, inForce(second, later, 5));
        assertEquals(ScheduleKind.LEISURE, inForce(second, 7 * 2400L, 5));
        assertEquals(ScheduleKind.SLEEP, inForce(second, 7 * 2400L, 7));
    }

    @Test
    public void changingAPlanOrSettingAnOverrideTakesOverAtTheNextSlotToo() {
        CompoundTag assigned = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.assign(RESIDENT, SchedulePlan.BALANCED_ID));
        assertEquals(SchedulePlan.STANDARD_ID,
            ResidentSchedules.at(assigned, IN_SLOT_THREE).planIdOf(RESIDENT));
        assertEquals(SchedulePlan.BALANCED_ID, ResidentSchedules.at(assigned, SLOT_FOUR).planIdOf(RESIDENT));

        CompoundTag own = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.override(RESIDENT, 3, ScheduleKind.LEISURE));
        assertFalse(ResidentSchedules.at(own, IN_SLOT_THREE).overridden(RESIDENT));
        assertTrue(ResidentSchedules.at(own, SLOT_FOUR).overridden(RESIDENT));
    }

    @Test
    public void aRefusedEditLeavesTheBagAsItWas() {
        CompoundTag kept = new CompoundTag();
        ResidentSchedules.Outcome outcome = ResidentSchedules.rewritten(kept, IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.SLEEP));
        assertTrue(outcome.refused());
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT, outcome.refusal());
        assertNull(outcome.bag());
    }

    @Test
    public void anEditThatChangesNothingWritesNothing() {
        ResidentSchedules.Outcome outcome = ResidentSchedules.rewritten(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.WORK));
        assertFalse(outcome.refused());
        assertFalse(outcome.changed());
        assertNull(outcome.bag());
    }

    @Test
    public void aKeptBagReadsBackTheSameAfterASave() {
        CompoundTag kept = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.assign(RESIDENT, SchedulePlan.BALANCED_ID));
        kept = edit(kept, IN_SLOT_THREE, state -> state.override(RESIDENT, 0, ScheduleKind.LEISURE));
        ScheduleState state = ResidentSchedules.at(kept, SLOT_FOUR);
        assertEquals(SchedulePlan.BALANCED_ID, state.planIdOf(RESIDENT));
        assertEquals("LWWWWLLSSS", state.slotsOf(RESIDENT));
        assertEquals(state, ScheduleState.parse(state.save()));
    }

    @Test
    public void theLatestRulesAreTheOnesAnEditLeftWaiting() {
        CompoundTag kept = edit(new CompoundTag(), IN_SLOT_THREE,
            state -> state.setSlot(SchedulePlan.STANDARD_ID, 3, ScheduleKind.LEISURE));
        assertEquals(ScheduleKind.LEISURE, ResidentSchedules.latest(kept).kindAt(RESIDENT, 3 * 2400L));
        assertEquals(Optional.of(4L), ResidentSchedules.waitingFrom(kept, IN_SLOT_THREE));
        assertEquals(Optional.empty(), ResidentSchedules.waitingFrom(kept, SLOT_FOUR));
        assertEquals(ScheduleState.fresh(), ResidentSchedules.latest(new CompoundTag()));
        assertEquals(Optional.empty(), ResidentSchedules.waitingFrom(new CompoundTag(), IN_SLOT_THREE));
    }

    @Test
    public void aBagWithNothingKeptYetHoldsTheRulesAColonyStartsWith() {
        ScheduleState state = ResidentSchedules.at(new CompoundTag(), IN_SLOT_THREE);
        assertEquals(ScheduleState.fresh(), state);
    }

    private static CompoundTag edit(CompoundTag bag, long dayTime,
            java.util.function.Function<ScheduleState, ScheduleState.Edit> change) {
        ResidentSchedules.Outcome outcome = ResidentSchedules.rewritten(bag, dayTime, change);
        assertFalse(outcome.refused());
        return outcome.bag();
    }

    /** What the rules in force at a day time say a slot holds. */
    private static ScheduleKind inForce(CompoundTag bag, long dayTime, int slot) {
        return ResidentSchedules.at(bag, dayTime).kindAt(RESIDENT, slot * 2400L);
    }
}
