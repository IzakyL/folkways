package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.plan.internal.Crew;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The schedule as the planning side reads it: which slot a day time falls in, whether work may be offered in it,
 * and that a hand read in one slot is read again when the slot turns.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScheduleGateGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ScheduleGateGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theStandardDayGatesWorkByTheClock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        Body body = PersonBody.RESIDENT.get().create(level);
        try {
            Resident resident = body.resident();
            helper.assertTrue(ScheduleGate.covers(resident), "a human work resident keeps a schedule");
            for (ResourceLocation kind : ResidentKinds.ids()) {
                helper.assertValueEqual(ScheduleGate.covers(new Resident(UUID.randomUUID(), kind)),
                    ResidentKinds.of(kind).orElseThrow().workDefaults(),
                    "only the kinds that work by default are covered: " + kind);
            }
            clocked(colony, helper, true, () -> {
                helper.assertValueEqual(now(colony, level, resident, 0), ScheduleKind.WORK, "06:00 opens work");
                helper.assertValueEqual(now(colony, level, resident, 14399), ScheduleKind.WORK,
                    "the work slot runs to 20:24");
                helper.assertValueEqual(now(colony, level, resident, 14400), ScheduleKind.LEISURE,
                    "20:24 opens leisure");
                helper.assertValueEqual(now(colony, level, resident, 16799), ScheduleKind.LEISURE,
                    "the leisure slot runs to 22:48");
                helper.assertValueEqual(now(colony, level, resident, 16800), ScheduleKind.SLEEP,
                    "22:48 opens the sleep block");
                helper.assertValueEqual(now(colony, level, resident, 23999), ScheduleKind.SLEEP,
                    "the night runs to the day boundary");
                helper.assertValueEqual(now(colony, level, resident, 24000), ScheduleKind.WORK,
                    "the next day opens work again");
                level.setDayTime(0);
                helper.assertTrue(ScheduleGate.workTime(colony, level, resident), "a work slot offers work");
                level.setDayTime(14400);
                helper.assertFalse(ScheduleGate.workTime(colony, level, resident), "leisure offers no work");
                level.setDayTime(16800);
                helper.assertFalse(ScheduleGate.workTime(colony, level, resident), "the night offers no work");
            });
            clocked(colony, helper, false, () -> {
                level.setDayTime(16800);
                helper.assertTrue(ScheduleGate.now(colony, level, resident).isEmpty(),
                    "a world with no day clock keeps no schedule");
                helper.assertTrue(ScheduleGate.workTime(colony, level, resident),
                    "and leaves work exactly as it was");
            });
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    // Acceptance 9.1 and the "next slot" rule: a personal override takes the resident out of work from the next
    // slot on, and a plan of no work at all is as valid as any other.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aPersonalOverrideTakesOverAtTheNextSlot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        Body body = PersonBody.RESIDENT.get().create(level);
        try {
            Resident resident = body.resident();
            clocked(colony, helper, true, () -> {
                // Every editable slot is set to leisure inside slot 0, the slot in hand.
                level.setDayTime(0);
                for (int slot = 0; slot < 7; slot++) {
                    helper.assertTrue(ResidentSchedules.override(colony, level.getDayTime(), resident.id(), slot,
                        ScheduleKind.LEISURE).isEmpty(), "slot " + slot + " is editable");
                }
                helper.assertTrue(ScheduleGate.workTime(colony, level, resident),
                    "the slot in hand keeps what it had");
                for (int slot = 1; slot < 7; slot++) {
                    level.setDayTime(slot * 2400L);
                    helper.assertFalse(ScheduleGate.workTime(colony, level, resident),
                        "the override takes over at the next boundary: slot " + slot);
                }
                level.setDayTime(24000L);
                helper.assertFalse(ScheduleGate.workTime(colony, level, resident),
                    "a plan of no work at all offers none in the next day's first slot");
                level.setDayTime(16800L);
                helper.assertFalse(ScheduleGate.workTime(colony, level, resident), "and the night stays sleep");
            });
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theSurveyReadsTheSlotIntoTheHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        ColonyData data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
        Body body = PersonBody.RESIDENT.get().create(level);
        // The survey is driven on its own: an urge that takes the resident over would take the hand out of
        // labour for a reason of its own, and this is about the slot alone.
        Survey survey = new Survey();
        try {
            body.mob().moveTo(helper.absolutePos(BlockPos.ZERO).above().getBottomCenter());
            level.addFreshEntity(body.mob());
            colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow(
                () -> new IllegalStateException("could not enrol the test resident"));
            body.joinColony(colony.id());
            InventoryObservations.publish(data, level, Map.of(body.id(), body), 100);
            Map<UUID, Body> present = Map.of(body.id(), body);
            clocked(colony, helper, true, () -> {
                level.setDayTime(0);
                survey.answer(level, data, present, (seen, supply) -> { }, ignored -> { });
                Optional<Crew.Hand> work = hand(survey, body.id());
                helper.assertTrue(work.isPresent() && work.get().workTime(),
                    "a work slot leaves the hand free to work");
                level.setDayTime(14400);
                survey.answer(level, data, present, (seen, supply) -> { }, ignored -> { });
                helper.assertTrue(hand(survey, body.id()).map(hand -> !hand.workTime()).orElse(false),
                    "the leisure slot takes the hand out of work");
                level.setDayTime(24000);
                survey.answer(level, data, present, (seen, supply) -> { }, ignored -> { });
                helper.assertTrue(hand(survey, body.id()).map(Crew.Hand::workTime).orElse(false),
                    "the next work slot reads the hand again");
            });
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    // Acceptance 17: the schedule is rules and a gate, nothing registered in the world.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theScheduleRegistersNoBlockItemOrEntity(GameTestHelper helper) {
        for (ResourceLocation id : BuiltInRegistries.BLOCK.keySet()) {
            helper.assertFalse(scheduleNamed(id), "no block was added for the schedule: " + id);
        }
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            helper.assertFalse(scheduleNamed(id), "no item was added for the schedule: " + id);
        }
        for (ResourceLocation id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
            helper.assertFalse(scheduleNamed(id), "no entity was added for the schedule: " + id);
        }
        helper.succeed();
    }

    private static boolean scheduleNamed(ResourceLocation id) {
        return id.getNamespace().startsWith("folkways") && id.getPath().contains("schedule");
    }

    private static ScheduleKind now(Colony colony, ServerLevel level, Resident resident, long dayTime) {
        level.setDayTime(dayTime);
        return ScheduleGate.now(colony, level, resident).orElseThrow();
    }

    private static Optional<Crew.Hand> hand(Survey survey, UUID resident) {
        return survey.hands().stream().filter(hand -> hand.id().equals(resident)).findFirst();
    }

    /**
     * Runs the body with this colony's day clock answered as asked, and the hour back where the world had it.
     * The world's own rule is never moved: a batch runs side by side, and the answer here is one colony's alone.
     */
    private static void clocked(Colony colony, GameTestHelper helper, boolean cycles, Runnable body) {
        ServerLevel level = helper.getLevel();
        long day = level.getDayTime();
        Boolean was = ScheduleGate.forcedCycles(colony);
        ScheduleGate.forceCycles(colony, cycles);
        try {
            body.run();
        } finally {
            level.setDayTime(day);
            ScheduleGate.forceCycles(colony, was);
        }
    }
}
