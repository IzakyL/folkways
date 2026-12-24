package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.core.schedule.api.SchedulePlan;
import io.github.izakyl.folkways.core.schedule.api.ScheduleState;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A colony's schedules on a live server: what a colony with nothing kept gives its residents, that plans,
 * assignments and personal overrides come back after the colony is saved and read again, that sleep may move but
 * never split or grow past three slots, and that all of it holds on a server run with no client attached and no talk
 * mod loaded.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ResidentScheduleGameTests {

    private static final long IN_SLOT_THREE = 3 * 2400L + 100;
    private static final long SLOT_FOUR = 4 * 2400L;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentScheduleGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aColonyWithNothingKeptGivesEveryResidentTheStandardDay(GameTestHelper helper) {
        Colony colony = new ColonyData().works();
        ScheduleState state = ResidentSchedules.read(colony, 0L);
        helper.assertValueEqual(state, ScheduleState.fresh(), "a colony starts with the two built-in plans");
        UUID resident = UUID.randomUUID();
        helper.assertValueEqual(state.planIdOf(resident), SchedulePlan.STANDARD_ID,
            "a resident given no plan follows the standard day");
        helper.assertValueEqual(state.slotsOf(resident), SchedulePlan.STANDARD_SLOTS,
            "the standard day is six slots of work, one of leisure and three of sleep");
        helper.assertTrue(ScheduleClock.slotOf(0L) == 0, "day tick 0, six in the morning, is slot 0");
        helper.assertTrue(ScheduleClock.slotOf(23_999L) == ScheduleClock.LAST_SLOT, "the day ends in the last slot");
        helper.assertValueEqual(SchedulePlan.standard().count(ScheduleKind.SLEEP), ScheduleClock.MAX_SLEEP_SLOTS,
            "the standard day keeps a full night of three sleep slots");
        helper.assertValueEqual(state.kindAt(resident, 7 * 2400L), ScheduleKind.SLEEP, "a sleeping slot holds sleep");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void plansAssignmentsAndOverridesSurviveAColonySave(GameTestHelper helper) {
        ColonyData data = new ColonyData();
        Colony colony = data.works();
        UUID resident = UUID.randomUUID();
        helper.assertTrue(ResidentSchedules.create(colony, IN_SLOT_THREE, "Mine").isEmpty(), "a plan can be made");
        String plan = ResidentSchedules.read(colony, SLOT_FOUR).ids().stream()
            .filter(id -> !id.equals(SchedulePlan.STANDARD_ID) && !id.equals(SchedulePlan.BALANCED_ID))
            .findFirst().orElseThrow();
        helper.assertTrue(ResidentSchedules.setSlot(colony, IN_SLOT_THREE, plan, 0, ScheduleKind.LEISURE).isEmpty(),
            "any slot can be set while the sleep stays whole");
        helper.assertTrue(ResidentSchedules.assign(colony, IN_SLOT_THREE, resident, plan).isEmpty(),
            "a resident can be given the plan");
        helper.assertTrue(ResidentSchedules.override(colony, IN_SLOT_THREE, resident, 1, ScheduleKind.LEISURE).isEmpty(),
            "a resident can keep a slot of their own");

        Colony restored = ColonyData.load(Reader.of(data.save(new CompoundTag()))).orElseThrow().works();
        ScheduleState state = ResidentSchedules.read(restored, SLOT_FOUR);
        helper.assertValueEqual(state.plan(plan).orElseThrow().slots(), "LWWWWWLSSS", "the plan's slots are kept");
        helper.assertValueEqual(state.planIdOf(resident), plan, "the assignment is kept");
        helper.assertTrue(state.overridden(resident), "the personal override is kept");
        helper.assertValueEqual(state.slotsOf(resident), "LLWWWWLSSS", "the override comes before the plan");

        ScheduleState before = ResidentSchedules.read(restored, IN_SLOT_THREE);
        helper.assertFalse(before.has(plan), "an edit does not reach back into the slot it was made in");
        helper.assertValueEqual(before.slotsOf(resident), SchedulePlan.STANDARD_SLOTS,
            "the slot in hand keeps what it had");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void sleepMayMoveButNeverSplitOrOverfillTheNight(GameTestHelper helper) {
        Colony colony = new ColonyData().works();
        helper.assertTrue(ResidentSchedules.setSlot(colony, IN_SLOT_THREE, SchedulePlan.STANDARD_ID, 0,
            ScheduleKind.SLEEP).isPresent(), "a fourth sleep slot is refused");
        helper.assertValueEqual(ResidentSchedules.read(colony, SLOT_FOUR).plan(SchedulePlan.STANDARD_ID)
            .orElseThrow().slots(), SchedulePlan.STANDARD_SLOTS, "a refused edit writes nothing");
        UUID resident = UUID.randomUUID();
        helper.assertTrue(ResidentSchedules.override(colony, IN_SLOT_THREE, resident, 8,
            ScheduleKind.WORK).isPresent(), "splitting the sleep slots is refused");
        helper.assertFalse(ResidentSchedules.read(colony, SLOT_FOUR).overridden(resident),
            "a refused override writes nothing");
        helper.assertTrue(ResidentSchedules.setSlot(colony, IN_SLOT_THREE, SchedulePlan.STANDARD_ID, 7,
            ScheduleKind.LEISURE).isEmpty(), "the first sleep slot may become leisure, leaving two");
        helper.assertValueEqual(ResidentSchedules.read(colony, SLOT_FOUR).plan(SchedulePlan.STANDARD_ID)
            .orElseThrow().slots(), "WWWWWWLLSS", "the shortened night is kept");
        helper.assertTrue(ResidentSchedules.setSlot(colony, IN_SLOT_THREE, SchedulePlan.STANDARD_ID, 0,
            ScheduleKind.SLEEP).isEmpty(), "sleep may join the run across the day boundary");
        helper.assertValueEqual(ResidentSchedules.read(colony, SLOT_FOUR).plan(SchedulePlan.STANDARD_ID)
            .orElseThrow().slots(), "SWWWWWLLSS", "the wrapped night is kept");
        helper.assertTrue(ResidentSchedules.setSlot(colony, IN_SLOT_THREE, SchedulePlan.STANDARD_ID, 0,
            ScheduleKind.WORK).isEmpty(), "the wrapped sleep slot may be taken away again");
        helper.assertValueEqual(ResidentSchedules.read(colony, SLOT_FOUR).plan(SchedulePlan.STANDARD_ID)
            .orElseThrow().slots(), "WWWWWWLLSS", "the shortened night is back");
        helper.assertTrue(ResidentSchedules.setSlot(colony, IN_SLOT_THREE, SchedulePlan.STANDARD_ID, 9,
            ScheduleKind.WORK).isEmpty(), "the last sleep slot may become work too");
        helper.assertValueEqual(ResidentSchedules.read(colony, SLOT_FOUR).plan(SchedulePlan.STANDARD_ID)
            .orElseThrow().slots(), "WWWWWWLLSW", "only the one sleep slot that was left stands");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void schedulesAreKeptOnAServerRunWithoutTheTalkMod(GameTestHelper helper) {
        helper.assertFalse(FMLEnvironment.dist.isClient(), "this run has no client attached");
        helper.assertFalse(ModList.get().isLoaded("folkways_talk"), "this suite runs without the talk mod");
        ColonyData data = new ColonyData();
        Colony colony = data.works();
        UUID resident = UUID.randomUUID();
        helper.assertTrue(ResidentSchedules.create(colony, IN_SLOT_THREE, "Mine").isEmpty(),
            "a plan can be made without the talk mod");
        String plan = ResidentSchedules.read(colony, SLOT_FOUR).ids().stream()
            .filter(id -> !id.equals(SchedulePlan.STANDARD_ID) && !id.equals(SchedulePlan.BALANCED_ID))
            .findFirst().orElseThrow();
        helper.assertTrue(ResidentSchedules.assign(colony, IN_SLOT_THREE, resident, plan).isEmpty(),
            "a resident can be given it");
        helper.assertTrue(ResidentSchedules.override(colony, IN_SLOT_THREE, resident, 0, ScheduleKind.LEISURE)
            .isEmpty(), "a resident can keep a slot of their own");
        Colony restored = ColonyData.load(Reader.of(data.save(new CompoundTag()))).orElseThrow().works();
        ScheduleState state = ResidentSchedules.read(restored, SLOT_FOUR);
        helper.assertValueEqual(state.planIdOf(resident), plan, "the assignment is kept on the server");
        helper.assertTrue(state.overridden(resident), "the personal override is kept on the server");
        helper.succeed();
    }
}
