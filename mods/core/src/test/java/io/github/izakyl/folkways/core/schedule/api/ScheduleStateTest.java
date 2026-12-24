package io.github.izakyl.folkways.core.schedule.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.Test;

public final class ScheduleStateTest {

    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();

    @Test
    public void aColonyStartsWithTheTwoBuiltInPlansAndNobodyAssigned() {
        ScheduleState state = ScheduleState.fresh();
        assertEquals(List.of(SchedulePlan.STANDARD_ID, SchedulePlan.BALANCED_ID), state.ids());
        assertEquals(SchedulePlan.STANDARD_ID, state.defaultPlanId());
        assertFalse(state.overridden(FIRST));
    }

    @Test
    public void aResidentGivenNoPlanFollowsTheStandardDay() {
        ScheduleState state = ScheduleState.fresh();
        assertEquals(SchedulePlan.STANDARD_ID, state.planIdOf(FIRST));
        assertEquals("WWWWWWLSSS", state.slotsOf(FIRST));
        assertEquals(ScheduleKind.WORK, state.kindAt(FIRST, 0L));
        assertEquals(ScheduleKind.LEISURE, state.kindAt(FIRST, 6 * 2400L));
        assertEquals(ScheduleKind.SLEEP, state.kindAt(FIRST, 7 * 2400L));
        assertEquals(ScheduleKind.SLEEP, state.kindAt(FIRST, 23_999L));
    }

    @Test
    public void assigningAPlanMovesOneResidentAndNoOther() {
        ScheduleState state = ScheduleState.fresh()
            .assign(FIRST, SchedulePlan.BALANCED_ID).state();
        assertEquals(SchedulePlan.BALANCED_ID, state.planIdOf(FIRST));
        assertEquals(SchedulePlan.STANDARD_ID, state.planIdOf(SECOND));
        assertEquals("WWWWWLLSSS", state.slotsOf(FIRST));
        assertEquals("WWWWWWLSSS", state.slotsOf(SECOND));
        assertEquals(1, state.usedBy(SchedulePlan.BALANCED_ID, List.of(FIRST, SECOND)));
        assertEquals(1, state.usedBy(SchedulePlan.STANDARD_ID, List.of(FIRST, SECOND)));
    }

    @Test
    public void aPersonalOverrideComesBeforeTheSharedPlan() {
        ScheduleState state = ScheduleState.fresh()
            .override(FIRST, 0, ScheduleKind.LEISURE).state();
        assertTrue(state.overridden(FIRST));
        assertEquals("LWWWWWLSSS", state.slotsOf(FIRST));
        assertEquals("WWWWWWLSSS", state.slotsOf(SECOND));
        assertEquals(ScheduleKind.LEISURE, state.kindAt(FIRST, 0L));
        assertEquals(ScheduleKind.WORK, state.kindAt(SECOND, 0L));
    }

    @Test
    public void anOverrideStartsFromThePlanTheResidentFollows() {
        ScheduleState state = ScheduleState.fresh()
            .assign(FIRST, SchedulePlan.BALANCED_ID).state()
            .override(FIRST, 0, ScheduleKind.WORK).state();
        assertEquals("WWWWWLLSSS", state.slotsOf(FIRST));
        assertTrue(state.overridden(FIRST));
    }

    @Test
    public void editingASharedPlanMovesItsFollowersButNotAnOverriddenResident() {
        ScheduleState state = ScheduleState.fresh()
            .override(FIRST, 0, ScheduleKind.LEISURE).state()
            .setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.LEISURE).state();
        assertEquals("LWWWWWLSSS", state.slotsOf(FIRST));
        assertEquals("LWWWWWLSSS", state.slotsOf(SECOND));
        assertEquals(SchedulePlan.STANDARD_ID, state.planIdOf(FIRST));
        assertTrue(state.overridden(FIRST));
        assertFalse(state.overridden(SECOND));
    }

    @Test
    public void restoringGivesTheResidentBackToTheirPlan() {
        ScheduleState state = ScheduleState.fresh()
            .override(FIRST, 0, ScheduleKind.LEISURE).state()
            .restore(FIRST).state();
        assertFalse(state.overridden(FIRST));
        assertEquals("WWWWWWLSSS", state.slotsOf(FIRST));
        assertFalse(ScheduleState.fresh().restore(FIRST).applied());
    }

    @Test
    public void aPlanSomebodyFollowsCannotBeDeleted() {
        ScheduleState state = ScheduleState.fresh()
            .create("mine", "Mine").state()
            .assign(FIRST, "mine").state();
        ScheduleState.Edit refused = state.delete("mine", List.of(FIRST, SECOND));
        assertFalse(refused.applied());
        assertEquals(ScheduleState.REFUSED_IN_USE, refused.refusal());
        assertTrue(state.has("mine"));
    }

    @Test
    public void aPlanNobodyFollowsIsDeletedAndItsFollowersFallBack() {
        ScheduleState state = ScheduleState.fresh()
            .create("mine", "Mine").state();
        ScheduleState.Edit deleted = state.delete("mine", List.of());
        assertTrue(deleted.applied());
        assertFalse(deleted.state().has("mine"));
    }

    @Test
    public void theBuiltInPlansStayForNewResidentsToFallTo() {
        ScheduleState state = ScheduleState.fresh();
        assertEquals(ScheduleState.REFUSED_BUILT_IN,
            state.delete(SchedulePlan.STANDARD_ID, List.of()).refusal());
        assertEquals(ScheduleState.REFUSED_BUILT_IN,
            state.delete(SchedulePlan.BALANCED_ID, List.of()).refusal());
    }

    @Test
    public void aPlanThatNoResidentFollowsIsUsedByNobody() {
        ScheduleState state = ScheduleState.fresh().create("mine", "Mine").state();
        assertEquals(0, state.usedBy("mine", List.of(FIRST)));
        assertTrue(state.delete("mine", List.of(FIRST)).applied());
    }

    @Test
    public void copyingKeepsTheSlotsAndTakesANewName() {
        ScheduleState state = ScheduleState.fresh()
            .copy(SchedulePlan.BALANCED_ID, "copy", "Copy").state();
        assertEquals("WWWWWLLSSS", state.plan("copy").orElseThrow().slots());
        assertEquals("Copy", state.plan("copy").orElseThrow().name());
        assertEquals(ScheduleState.REFUSED_TAKEN,
            ScheduleState.fresh().copy(SchedulePlan.BALANCED_ID, SchedulePlan.STANDARD_ID, "Copy").refusal());
        assertEquals(ScheduleState.REFUSED_UNKNOWN,
            ScheduleState.fresh().copy("absent", "copy", "Copy").refusal());
    }

    @Test
    public void aNameIsNeededToMakeOrRenameAPlan() {
        assertEquals(ScheduleState.REFUSED_NAME, ScheduleState.fresh().create("mine", "  ").refusal());
        assertEquals(ScheduleState.REFUSED_NAME,
            ScheduleState.fresh().rename(SchedulePlan.STANDARD_ID, "").refusal());
        assertEquals(ScheduleState.REFUSED_UNKNOWN, ScheduleState.fresh().rename("absent", "Name").refusal());
    }

    @Test
    public void sleepCanBePlacedAnywhereSoLongAsItStaysOneRunOfAtMostThree() {
        ScheduleState state = ScheduleState.fresh();
        ScheduleState.Edit shortened = state.setSlot(SchedulePlan.STANDARD_ID, 7, ScheduleKind.LEISURE);
        assertTrue(shortened.applied());
        assertEquals("WWWWWWLLSS", shortened.state().plan(SchedulePlan.STANDARD_ID).orElseThrow().slots());
        assertEquals(2, shortened.state().sleepSlots(FIRST));
        assertEquals(1, shortened.state().sleepDeficit(FIRST));
        ScheduleState.Edit loosened = state.setSlot(SchedulePlan.STANDARD_ID, 9, ScheduleKind.WORK);
        assertTrue(loosened.applied());
        assertEquals("WWWWWWLSSW", loosened.state().plan(SchedulePlan.STANDARD_ID).orElseThrow().slots());
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT,
            state.setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.SLEEP).refusal());
        assertEquals(ScheduleState.REFUSED_SLEEP_CONTIGUOUS,
            state.override(FIRST, 8, ScheduleKind.WORK).refusal());
        ScheduleState.Edit wrapped = shortened.state().setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.SLEEP);
        assertTrue(wrapped.applied());
        assertEquals("SWWWWWLLSS", wrapped.state().slotsOf(FIRST));
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT,
            state.setSlot(SchedulePlan.STANDARD_ID, 6, ScheduleKind.SLEEP).refusal());
        assertEquals(ScheduleState.REFUSED_SLOT,
            state.setSlot(SchedulePlan.STANDARD_ID, 10, ScheduleKind.WORK).refusal());
        assertEquals(ScheduleState.REFUSED_SLOT, state.override(FIRST, -1, ScheduleKind.WORK).refusal());
        assertEquals(ScheduleState.REFUSED_UNKNOWN, state.setSlot("absent", 0, ScheduleKind.WORK).refusal());
    }

    @Test
    public void aNightCanBeMovedToTheMorningByEditingOneSlotAtATime() {
        ScheduleState state = ScheduleState.fresh();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 9, ScheduleKind.WORK).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 8, ScheduleKind.WORK).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 7, ScheduleKind.WORK).state();
        assertEquals(0, state.sleepSlots(SECOND));
        state = state.setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.SLEEP).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 1, ScheduleKind.SLEEP).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 2, ScheduleKind.SLEEP).state();
        assertEquals("SSSWWWLWWW", state.slotsOf(SECOND));
        assertEquals(3, state.sleepSlots(SECOND));
        assertEquals(0, state.sleepDeficit(SECOND));
        assertEquals(ScheduleState.REFUSED_SLEEP_LIMIT,
            state.setSlot(SchedulePlan.STANDARD_ID, 3, ScheduleKind.SLEEP).refusal());
    }

    @Test
    public void sleepShortOfThreeLeavesAFatigueDeficit() {
        ScheduleState state = ScheduleState.fresh();
        assertEquals(3, state.sleepSlots(FIRST));
        assertEquals(0, state.sleepDeficit(FIRST));
        state = state.setSlot(SchedulePlan.STANDARD_ID, 9, ScheduleKind.WORK).state();
        assertEquals(2, state.sleepSlots(FIRST));
        assertEquals(1, state.sleepDeficit(FIRST));
        state = state.setSlot(SchedulePlan.STANDARD_ID, 8, ScheduleKind.WORK).state();
        assertEquals(2, state.sleepDeficit(FIRST));
        state = state.setSlot(SchedulePlan.STANDARD_ID, 7, ScheduleKind.WORK).state();
        assertEquals(0, state.sleepSlots(FIRST));
        assertEquals(3, state.sleepDeficit(FIRST));
    }

    @Test
    public void sleepMayWrapAcrossTheDayBoundary() {
        ScheduleState state = ScheduleState.fresh();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 7, ScheduleKind.WORK).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 8, ScheduleKind.WORK).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 0, ScheduleKind.SLEEP).state();
        state = state.setSlot(SchedulePlan.STANDARD_ID, 1, ScheduleKind.SLEEP).state();
        assertEquals("SSWWWWLWWS", state.slotsOf(FIRST));
        assertEquals(3, state.sleepSlots(FIRST));
        assertEquals(0, state.sleepDeficit(FIRST));
        assertEquals(7200, state.sleepRunTicks(FIRST));
        assertEquals(4800, state.sleepTicksLeft(FIRST, 0L));
        assertEquals(2390, state.sleepTicksLeft(FIRST, 2400L + 10));
        assertEquals(7200, state.sleepTicksLeft(FIRST, 9 * 2400L));
        assertEquals(4800, state.sleepTicksLeft(FIRST, 10 * 2400L));
        assertEquals(2390, state.sleepTicksLeft(FIRST, 10 * 2400L + 2400L + 10));
        assertEquals(0, state.sleepTicksLeft(FIRST, 2 * 2400L));
        assertEquals(4800L, state.lastSleepEnd(FIRST, 24000L).orElseThrow());
        assertEquals(4800L, state.lastSleepEnd(FIRST, 28799L).orElseThrow());
        assertEquals(28800L, state.lastSleepEnd(FIRST, 28800L).orElseThrow());
        assertEquals(28800L, state.lastSleepEnd(FIRST, 30000L).orElseThrow());
        ScheduleState empty = ScheduleState.fresh()
            .setSlot(SchedulePlan.STANDARD_ID, 9, ScheduleKind.WORK).state()
            .setSlot(SchedulePlan.STANDARD_ID, 8, ScheduleKind.WORK).state()
            .setSlot(SchedulePlan.STANDARD_ID, 7, ScheduleKind.WORK).state();
        assertTrue(empty.lastSleepEnd(FIRST, 1000L).isEmpty());
    }

    @Test
    public void sleepTicksLeftRunsToTheEndOfTheSleepRun() {
        ScheduleState state = ScheduleState.fresh();
        assertEquals(7200, state.sleepTicksLeft(FIRST, 7 * 2400L));
        assertEquals(7100, state.sleepTicksLeft(FIRST, 7 * 2400L + 100));
        assertEquals(1, state.sleepTicksLeft(FIRST, 10 * 2400L - 1));
        assertEquals(0, state.sleepTicksLeft(FIRST, 6 * 2400L));
        ScheduleState evening = state.setSlot(SchedulePlan.STANDARD_ID, 7, ScheduleKind.LEISURE).state();
        assertEquals(0, evening.sleepTicksLeft(FIRST, 7 * 2400L));
        assertEquals(4800, evening.sleepTicksLeft(FIRST, 8 * 2400L));
        assertEquals(2390, evening.sleepTicksLeft(FIRST, 9 * 2400L + 10));
    }

    @Test
    public void aPlanOfNoWorkAtAllCanBeMadeAndSaved() {
        ScheduleState state = ScheduleState.fresh()
            .create("idle", "Idle").state()
            .setSlot("idle", 0, ScheduleKind.LEISURE).state()
            .setSlot("idle", 1, ScheduleKind.LEISURE).state()
            .setSlot("idle", 2, ScheduleKind.LEISURE).state()
            .setSlot("idle", 3, ScheduleKind.LEISURE).state()
            .setSlot("idle", 4, ScheduleKind.LEISURE).state()
            .setSlot("idle", 5, ScheduleKind.LEISURE).state()
            .setSlot("idle", 6, ScheduleKind.LEISURE).state();
        assertEquals("LLLLLLLSSS", state.plan("idle").orElseThrow().slots());
        assertEquals("LLLLLLLSSS", ScheduleState.parse(state.save()).plan("idle").orElseThrow().slots());
    }

    @Test
    public void rulesSurviveBeingSavedAndReadBack() {
        ScheduleState state = ScheduleState.fresh()
            .create("mine", "Mine").state()
            .assign(FIRST, "mine").state()
            .override(SECOND, 3, ScheduleKind.LEISURE).state()
            .setSlot(SchedulePlan.BALANCED_ID, 6, ScheduleKind.WORK).state();
        ScheduleState read = ScheduleState.parse(state.save());
        assertEquals(state, read);
        assertEquals("mine", read.planIdOf(FIRST));
        assertTrue(read.overridden(SECOND));
        assertEquals("WWWLWWLSSS", read.slotsOf(SECOND));
        assertEquals("WWWWWLWSSS", read.plan(SchedulePlan.BALANCED_ID).orElseThrow().slots());
    }

    @Test
    public void aResidentWithSlotsOfTheirOwnDoesNotHoldAPlanInUse() {
        ScheduleState state = ScheduleState.fresh()
            .create("mine", "Mine").state()
            .assign(FIRST, "mine").state()
            .override(FIRST, 0, ScheduleKind.LEISURE).state();
        assertEquals(0, state.usedBy("mine", List.of(FIRST)));
        assertEquals(1, state.usedBy(SchedulePlan.STANDARD_ID, List.of(FIRST, SECOND)));
        ScheduleState.Edit deleted = state.delete("mine", List.of(FIRST));
        assertTrue(deleted.applied());
        assertFalse(deleted.state().has("mine"));
        assertTrue(deleted.state().overridden(FIRST));
        assertEquals(SchedulePlan.STANDARD_ID, deleted.state().planIdOf(FIRST));
        assertEquals("LWWWWWLSSS", deleted.state().slotsOf(FIRST));
    }

    @Test
    public void aSavedKeyCannotTurnABuiltInPlanIntoOneAPlayerMade() {
        CompoundTag saved = ScheduleState.fresh().save();
        ListTag plans = saved.getList("plans", Tag.TAG_COMPOUND);
        plans.getCompound(0).putString("key", "");
        plans.getCompound(1).putString("key", SchedulePlan.STANDARD_KEY);
        ScheduleState read = ScheduleState.parse(saved);
        assertTrue(read.plan(SchedulePlan.STANDARD_ID).orElseThrow().builtIn());
        assertTrue(read.plan(SchedulePlan.BALANCED_ID).orElseThrow().builtIn());
        assertEquals(ScheduleState.REFUSED_BUILT_IN, read.delete(SchedulePlan.STANDARD_ID, List.of()).refusal());
        assertEquals(ScheduleState.REFUSED_BUILT_IN, read.delete(SchedulePlan.BALANCED_ID, List.of()).refusal());
    }

    @Test
    public void aDamagedBagIsReadAsShapeItCanStillBe() {
        CompoundTag saved = ScheduleState.fresh()
            .assign(FIRST, SchedulePlan.BALANCED_ID).state().save();
        saved.getCompound("assigned").putString(FIRST.toString(), "absent");
        saved.getCompound("overrides").putString(SECOND.toString(), "WWWS");
        saved.getCompound("overrides").putString("not-a-uuid", "WWWWWWW");
        ScheduleState read = ScheduleState.parse(saved);
        assertEquals(SchedulePlan.STANDARD_ID, read.planIdOf(FIRST));
        assertFalse(read.overridden(SECOND));
        assertEquals(2, read.plans().size());
    }

    @Test
    public void anOldSevenSlotOverrideReadsBackWithItsSleepBlockRestored() {
        CompoundTag saved = new CompoundTag();
        saved.put("overrides", new CompoundTag());
        saved.getCompound("overrides").putString(FIRST.toString(), "LWWWWWW");
        saved.getCompound("overrides").putString(SECOND.toString(), "SWWWWWW");
        ScheduleState read = ScheduleState.parse(saved);
        assertTrue(read.overridden(FIRST));
        assertEquals("LWWWWWWSSS", read.slotsOf(FIRST));
        assertEquals(3, read.sleepSlots(FIRST));
        assertFalse(read.overridden(SECOND));
    }

    @Test
    public void tenSlotOverridesAreReadBackButAMisshapenSleepIsDropped() {
        CompoundTag saved = new CompoundTag();
        saved.put("overrides", new CompoundTag());
        saved.getCompound("overrides").putString(FIRST.toString(), "SSSWWLLWWW");
        saved.getCompound("overrides").putString(SECOND.toString(), "SWWWWWSSWW");
        ScheduleState read = ScheduleState.parse(saved);
        assertTrue(read.overridden(FIRST));
        assertEquals("SSSWWLLWWW", read.slotsOf(FIRST));
        assertFalse(read.overridden(SECOND));
        saved.getCompound("overrides").putString(SECOND.toString(), "SSWWWWWWWS");
        ScheduleState wrapped = ScheduleState.parse(saved);
        assertTrue(wrapped.overridden(SECOND));
        assertEquals("SSWWWWWWWS", wrapped.slotsOf(SECOND));
    }

    @Test
    public void anEmptyBagReadsAsTheRulesAColonyStartsWith() {
        assertEquals(ScheduleState.fresh(), ScheduleState.parse(new CompoundTag()));
    }
}
