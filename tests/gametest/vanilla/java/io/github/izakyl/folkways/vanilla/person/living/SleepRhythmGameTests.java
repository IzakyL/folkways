package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.effect.perk.PerkLibrary;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.runtime.ColonyLabor;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.core.schedule.api.SchedulePlan;
import io.github.izakyl.folkways.core.testing.DayClock;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.internal.BodyRunner;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SleepRhythmGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SleepRhythmGameTests.class);
    }

    // Far enough that the walk home starts before dusk, near enough that the lead stays under its cap.
    private static final int FAR = 150;

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void sleepFollowsCustomAndOvernightHours(GameTestHelper helper) {
        // A fixed shift still decides when a resident is on duty; the night itself belongs to the schedule's
        // fixed block, which no shift can move or shorten.
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            Fixture fixture = new Fixture(helper, true, 0);
            try {
                UUID id = fixture.body.id();
                var living = fixture.living;
                living.setShift(id, Optional.of(new WorkingHours(4000, 10000)));
                level.setDayTime(10000);
                helper.assertFalse(living.onDuty(level, id), "16:00 is outside the window");
                helper.assertTrue(fixture.settledSleep().isEmpty(),
                    "a work slot asks for no sleep, whatever the shift says");
                helper.assertTrue(fixture.offDuty(), "an off-duty shift still holds the resident out of labour");
                level.setDayTime(24000 + 4000);
                helper.assertTrue(living.onDuty(level, id) && fixture.settledSleep().isEmpty()
                    && !fixture.offDuty(), "work begins at 10:00");

                living.setShift(id, Optional.of(new WorkingHours(16000, 2000)));
                level.setDayTime(24000 + 18000);
                helper.assertTrue(living.onDuty(level, id), "22:00 to 08:00 includes midnight");
                level.setDayTime(2 * 24000);
                helper.assertTrue(living.onDuty(level, id), "work continues past tick zero");
                level.setDayTime(2 * 24000 + 2000);
                helper.assertTrue(fixture.settledSleep().isEmpty(),
                    "an on-duty morning in a work slot is not a rest");
                level.setDayTime(2 * 24000 + 16800);
                helper.assertValueEqual(ticks(fixture.settledSleep().orElseThrow()), 24000 - 16800,
                    "the fixed block runs to the 06:00 day boundary, shift or no shift");
                living.setShift(id, Optional.of(WorkingHours.DEFAULT));
                helper.assertTrue(fixture.settledSleep().isPresent(),
                    "changing to active hours does not release a sleeper the schedule sent to bed");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void shiftsFollowTheColonyUnlessOverridden(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(6000);
            Fixture fixture = new Fixture(helper, true, 0);
            try {
                UUID id = fixture.body.id();
                var front = (ColonyFront) Fronts.of(fixture.colony);
                var view = fixture.colony.view(level);
                var living = fixture.living;
                helper.assertTrue(living.onDuty(level, id), "flexible by default");
                front.setSetting(LivingContent.ID, LivingContent.SHIFT.key(),
                    new ColonySettings.Value.Hours(new WorkingHours(12500, 23500)));
                helper.assertTrue(fixture.offDuty(),
                    "the night shift is excluded from daytime labour");
                helper.assertTrue(fixture.settledSleep().isEmpty(),
                    "a work slot asks for no sleep, night shift or not");
                level.setDayTime(SleepRhythm.DUSK);
                helper.assertTrue(fixture.settledSleep().isEmpty() && living.onDuty(level, id),
                    "handover puts the night shift on duty");
                living.setShift(id, Optional.of(WorkingHours.DEFAULT));
                helper.assertTrue(fixture.settledSleep().isEmpty(),
                    "a personal day shift buys no sleep in a work slot");
                var reloaded = new LivingPresence(fixture.colony);
                helper.assertFalse(reloaded.onDuty(level, id), "a personal shift survives reload");
                helper.assertValueEqual(reloaded.reading(id, view).getCompound("shift"), WorkingHours.DEFAULT.save(),
                    "detail shows the override");
                reloaded.setShift(id, Optional.empty());
                helper.assertTrue(new LivingPresence(fixture.colony).onDuty(level, id), "clearing restores inheritance");
                front.setSetting(LivingContent.ID, LivingContent.SHIFT.key(),
                    new ColonySettings.Value.Hours(WorkingHours.DEFAULT));
                helper.assertFalse(reloaded.onDuty(level, id), "later changes reach inheriting residents");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aStoppedClockReadsTheWorldsOwnDays(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(6000);
            Fixture fixture = new Fixture(helper, false, 0);
            try {
                UUID id = fixture.body.id();
                SleepRhythm rhythm = SleepRhythm.of(fixture.colony, level, WorkingHours.FLEXIBLE);
                helper.assertFalse(rhythm.cycles(), "a stopped clock keeps no day clock");
                helper.assertValueEqual(rhythm.now(), Math.floorMod(level.getGameTime(), (long) SleepRhythm.DAY),
                    "the world's own age is the fallback clock");
                helper.assertTrue(rhythm.onDuty(), "flexible hours never lock the resident out");
                SleepRhythm shifted = SleepRhythm.of(fixture.colony, level, WorkingHours.DEFAULT);
                helper.assertValueEqual(shifted.now(), Math.floorMod(level.getGameTime(), (long) SleepRhythm.DAY),
                    "a stopped clock reads the same age whatever the shift");
                fixture.living.setShift(id, Optional.of(WorkingHours.DEFAULT));
                helper.assertValueEqual(fixture.living.reading(id, fixture.colony.view(level)).getCompound("shift"),
                    WorkingHours.DEFAULT.save(), "detail shows the shift");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theFallbackRhythmSleepsThroughTheNightAndNeverPastDawn(GameTestHelper helper) {
        SleepRhythm noon = new SleepRhythm(true, 6000);
        SleepRhythm midnight = new SleepRhythm(true, 18000);
        helper.assertFalse(noon.nightAt(0), "noon is not night");
        helper.assertTrue(midnight.nightAt(0) && midnight.sleepDue(0), "midnight asks for sleep");
        helper.assertValueEqual(midnight.sleepTicks(0), SleepRhythm.DAWN - 18000, "a night's sleep ends at dawn");
        helper.assertValueEqual(new SleepRhythm(true, 12000).sleepTicks(1000), SleepRhythm.DAWN - 13000,
            "the night is read from the arrival hour");
        helper.assertValueEqual(new SleepRhythm(true, 24000 + 12000).sleepTicks(1000), SleepRhythm.DAWN - 13000,
            "the day count is dropped");
        helper.assertTrue(new SleepRhythm(true, 12000).nightAt(1000) && !new SleepRhythm(true, 12000).nightAt(0),
            "a walk that ends after dusk counts as night");
        helper.assertValueEqual(SleepRhythm.lead(0), 0, "a resident at the bed needs no lead");
        helper.assertValueEqual(SleepRhythm.lead(100_000), SleepRhythm.MAX_LEAD, "the lead is capped");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void uncoveredResidentsKeepTheFallbackRhythmOfTheirShift(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            Fixture fixture = new Fixture(helper, false, 0);
            try {
                helper.assertFalse(ScheduleGate.applies(fixture.colony, level, fixture.body.resident()),
                    "no schedule covers a resident without a day clock");
                SleepRhythm flexible = SleepRhythm.of(fixture.colony, level, WorkingHours.FLEXIBLE);
                helper.assertFalse(flexible.scheduled(), "flexible hours keep the night rhythm");
                helper.assertFalse(flexible.onDuty() == false, "flexible hours stay on duty");
                long now = flexible.now();
                int start = (int) ((now + 3000) / WorkingHours.STEP * WorkingHours.STEP % WorkingHours.DAY);
                WorkingHours off = new WorkingHours(start, (start + 4000) % WorkingHours.DAY);
                SleepRhythm offDuty = SleepRhythm.of(fixture.colony, level, off);
                helper.assertFalse(offDuty.onDuty(), "a shift starting later leaves the resident off duty");
                helper.assertTrue(offDuty.sleepDue(0), "off duty asks for the fallback sleep");
                helper.assertValueEqual(offDuty.sleepTicks(0), Math.floorMod(start - (int) now, WorkingHours.DAY),
                    "the off-duty sleep runs to the shift's start");
                int coveredStart = (int) Math.floorMod(now - 3000, WorkingHours.DAY) / WorkingHours.STEP * WorkingHours.STEP;
                SleepRhythm onDuty = SleepRhythm.of(fixture.colony, level,
                    new WorkingHours(coveredStart, (coveredStart + 6000) % WorkingHours.DAY));
                helper.assertTrue(onDuty.onDuty() && !onDuty.sleepDue(0),
                    "a shift covering the hour keeps the resident awake");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void farResidentsSetOffWithTheSleepBlock(GameTestHelper helper) {
        // Nothing brings the walk home forward: the block opens at 22:48 and the night is counted from there.
        atHour(helper, () -> {
            int dusk = SleepRhythm.DUSK - 500;
            helper.assertTrue(sleep(helper, true, dusk, 0).isEmpty(), "a resident beside the bed waits for the block");
            helper.assertTrue(sleep(helper, true, dusk, FAR).isEmpty(),
                "a resident far from the bed does not set off before the block either");
            int lead = SleepRhythm.lead(FAR);
            helper.assertTrue(lead > 500 && lead < SleepRhythm.MAX_LEAD,
                "the old rhythm would have brought this walk forward: " + lead);
            int night = ticks(sleep(helper, true, 16800, FAR).orElseThrow(() -> new GameTestAssertException(
                "the block itself starts the walk home")));
            helper.assertValueEqual(night, 24000 - 16800, "the night is counted from the block, not from arrival");
            helper.assertValueEqual(night, ticks(sleep(helper, true, 16800, 0).orElseThrow()),
                "the distance from the bed adds no lead");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anEngagedSleeperHoldsTheBlockUntilTheDayBoundary(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, true, 0);
            try {
                helper.getLevel().setDayTime(18000);
                helper.assertTrue(fixture.sleep().isPresent(), "the fixed block engages the night");
                helper.getLevel().setDayTime(19000);
                helper.assertTrue(fixture.settledSleep().isPresent(),
                    "nothing drops an engaged sleeper inside the block");
                helper.getLevel().setDayTime(24000);
                helper.assertTrue(fixture.settledSleep().isEmpty(),
                    "the day boundary ends an engaged, unrested sleep");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aCompletedNightGrantsTheRestedMoodScaledByRestRate(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(16800);
            Fixture fixture = new Fixture(helper, true, 0);
            try {
                UUID id = fixture.body.id();
                long restedBefore = fixture.living.mood(id).since(Mood.Kind.RESTED);
                helper.assertTrue(fixture.living.slept(id, level, false), "an incomplete night is still booked");
                helper.assertValueEqual(fixture.living.mood(id).since(Mood.Kind.RESTED), restedBefore,
                    "a partial night grants no rested mood");
                helper.assertTrue(fixture.living.slept(id, level, true), "a completed night is credited");
                Mood mood = fixture.living.mood(id);
                helper.assertValueEqual(mood.since(Mood.Kind.RESTED), level.getGameTime(),
                    "the rested mood is refreshed");
                double rate = fixture.living.effects(id, level, fixture.bed).value(Stats.REST_RATE);
                int expected = (int) Math.round(4 * rate);
                ListTag memories = mood.save().getList("memories", Tag.TAG_COMPOUND);
                helper.assertTrue(expected > 0, "the default bedroom grants a positive rest recovery");
                boolean rested = false;
                for (Tag entry : memories) {
                    if (entry instanceof CompoundTag memory && "rested".equals(memory.getString("id"))
                            && memory.getInt("amount") == expected) {
                        rested = true;
                    }
                }
                helper.assertTrue(rested, "the rested mood scales with the sleep recovery rate: " + expected);
                level.setDayTime(24000 + 16800);
                helper.assertTrue(fixture.settledSleep().isPresent(), "the schedule opens sleep again the next night");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anOldLivingBagWithRestLoadsAndFatigueComesFromTheSchedule(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            Colony colony = Colonies.mint(level.getServer());
            DayClock clock = DayClock.of(colony, true);
            Body body = PersonBody.RESIDENT.get().create(level);
            UUID resident = body.resident().id();
            try {
                BlockPos bed = helper.absolutePos(new BlockPos(1, 2, 1));
                colony.keep(LivingContent.ID, Writer.of(new LivingPresence(colony).save()).blob("pets",
                        Writer.of().longValue("next_attempt", -1L).uuids("pets", List.of()).tag())
                    .children("hunger", List.of(resident), id -> Writer.of().uuid("resident", id)
                        .integer("FoodLevel", 20).decimal("Saturation", 5).decimal("Exhaustion", 0).tag())
                    .children("rest", List.of(resident), id -> Writer.of().uuid("resident", id)
                        .decimal("Tired", 950).tag())
                    .children("claims", List.of(resident), id -> Writer.of().uuid("resident", id)
                        .blob("bed", WorldPos.of(level, bed).save()).tag()).tag());
                LivingPresence living = new LivingPresence(colony);
                level.setDayTime(7 * 2400L);
                var reading = living.reading(resident, colony.view(level));
                helper.assertValueEqual(reading.getInt("fatigue"), 0,
                    "the standard schedule means a rested resident regardless of an old rest field");
                helper.assertValueEqual(reading.getInt("sleep_slots"), 3,
                    "three sleep slots are read from the schedule");
                helper.assertFalse(living.save().contains("rest"), "the old rest field is no longer written");
                helper.assertTrue(living.urges(TestWorker.of(body), colony.view(level)).stream()
                    .noneMatch(urge -> urge.id().equals(LivingPresence.EAT)),
                    "the old bag still loads into the living service");
            } finally {
                body.mob().discard();
                colony.raze();
                clock.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void skippingTheNightWakesTheSleeperRestedAndReadyForTheNextNight(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 10500, false)) {
            run.tick(100);
            run.assertDisplayedFatigue(0);
            long restedBefore = run.restedAt();
            run.skipNight(10900);
            run.tick(1);
            helper.assertValueEqual(run.runner.lastDone(), run.sleep, "the skipped night completes sleep");
            helper.assertFalse(run.fixture.body.mob().isSleeping(), "the resident gets up in the morning");
            run.assertDisplayedFatigue(0);
            helper.assertValueEqual(run.restedAt(), run.level.getGameTime(),
                "the skipped night grants the rested mood");
            helper.assertTrue(restedBefore < run.restedAt(), "a completed night refreshes the rested mood");
            atHour(helper, () -> {
                int dusk = SleepRhythm.DUSK - 500;
                helper.getLevel().setDayTime(dusk);
                helper.assertTrue(run.fixture.settledSleep().isEmpty(),
                    "the resident does not sleep before the next block opens");
                helper.getLevel().setDayTime(16800);
                helper.assertTrue(run.fixture.settledSleep().isPresent(),
                    "the resident goes to bed again in the next block");
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aShortSkipLeavesTheRemainingSleepToFinish(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 50, false)) {
            run.tick(10);
            run.skipNight(30);
            run.tick(10);
            helper.assertTrue(run.fixture.body.mob().isSleeping(), "the last ten ticks still need to be slept");
            run.tick(1);
            helper.assertValueEqual(run.runner.lastDone(), run.sleep, "the skip advances sleep exactly once");
            helper.assertValueEqual(run.restedAt(), run.level.getGameTime(),
                "the finished night grants the rested mood");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void interruptedSleepCreditsOnlyTheTicksInBed(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 100, false)) {
            long rested = run.restedAt();
            run.tick(11);
            helper.assertTrue(run.fixture.body.mob().isSleeping(), "the resident is lying in bed");
            run.runner.letGo(run.level, run.fixture.body);
            helper.assertValueEqual(run.restedAt(), rested,
                "a short partial sleep does not refresh rested mood");
            run.assertDisplayedFatigue(0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void eatingSuspendsSleepWithoutRestartingItsProgress(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 50, false)) {
            long rested = run.restedAt();
            run.tick(17);
            run.assertDisplayedFatigue(0);
            run.eat();
            run.assertDisplayedFatigue(0);
            helper.assertValueEqual(run.restedAt(), rested, "suspension does not settle sleep");
            run.tick(33);
            helper.assertTrue(run.fixture.body.pack().getItem(0).isEmpty(), "the resident finished eating");
            run.fixture.body.mob().moveTo(Vec3.atBottomCenterOf(run.stand));
            run.runner.resume(run.level, run.fixture.body);
            run.tick(33);
            helper.assertTrue(run.fixture.body.mob().isSleeping(), "the resumed resident is lying in bed");
            helper.assertValueEqual(run.restedAt(), rested, "credit waits until completion");
            run.tick(1);
            helper.assertValueEqual(run.runner.lastDone(), run.sleep, "sleep finishes after fifty total ticks");
            helper.assertValueEqual(run.restedAt(), run.level.getGameTime(),
                "completion refreshes the rested mood");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void suspendedSleepStillCreditsItsTicksWhenRevoked(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 40, false)) {
            run.tick(10);
            Urge eat = run.eat();
            run.skipNight(9000);
            run.runner.cancelMissingUrges(run.level, run.fixture.body, List.of(eat));
            helper.assertValueEqual(run.restedAt(), run.level.getGameTime(),
                "a quarter of the plan refreshes rested mood");
            run.assertDisplayedFatigue(0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void droppingSleepOnTheWayToBedCreditsNothing(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 50, true)) {
            helper.assertTrue(run.runner.approaching(run.sleep.id()), "the resident is approaching the bed");
            run.tick(3);
            helper.assertFalse(run.fixture.body.mob().isSleeping(), "the resident has yet to lie down");
            long rested = run.restedAt();
            run.skipNight(9000);
            run.runner.letGo(run.level, run.fixture.body);
            helper.assertValueEqual(run.restedAt(), rested, "approaching earns no sleep credit");
            run.assertDisplayedFatigue(0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void schemeBNoBedAndUnsleptNightsCarryAtLeastOneGrade(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(16800);
            Fixture noBed = new Fixture(helper, true, 0, false);
            noBed.hold();
            try {
                UUID id = noBed.body.id();
                var view = noBed.colony.view(level);
                CompoundTag detail = noBed.living.reading(id, view);
                helper.assertValueEqual(detail.getInt("fatigue"), 1,
                    "without a bed a full schedule still leaves at least one grade");
                helper.assertValueEqual(detail.getInt("fatigue_max"), 3, "the usual cap is three");
                var gauge = (Line.Gauge) noBed.living.lookLines(id, view).get(1);
                helper.assertValueEqual(gauge.value(), 1, "the moon shows one grade");
                helper.assertValueEqual(gauge.max(), 3, "the moon is scaled to the cap");
            } finally {
                noBed.close();
            }
            level.setDayTime(16800);
            Fixture withBed = new Fixture(helper, true, 0);
            withBed.hold();
            try {
                UUID id = withBed.body.id();
                var view = withBed.colony.view(level);
                helper.assertValueEqual(withBed.living.reading(id, view).getInt("fatigue"), 0,
                    "a new resident has not yet missed a night");
                level.setDayTime(24000);
                CompoundTag detail = withBed.living.reading(id, view);
                helper.assertValueEqual(detail.getInt("fatigue"), 1,
                    "a night that passed without sleeping leaves one grade");
                helper.assertValueEqual(detail.getInt("fatigue_max"), 3, "the cap stays three");
                var gauge = (Line.Gauge) withBed.living.lookLines(id, view).get(1);
                helper.assertValueEqual(gauge.value(), 1, "the moon shows the missed night");
                helper.assertValueEqual(gauge.max(), 3, "the moon keeps the usual cap");
                helper.assertTrue(withBed.living.slept(id, level, true), "the night can be completed");
                helper.assertValueEqual(withBed.living.reading(id, view).getInt("fatigue"), 0,
                    "a slept night clears the missed-night grade");
            } finally {
                withBed.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void vigorousCapsFatigueAtTwoWithSchemeB(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(16800);
            Fixture fixture = new Fixture(helper, true, 0);
            fixture.hold();
            grantPerk(fixture.body, PerkLibrary.VIGOROUS, 1);
            try {
                UUID id = fixture.body.id();
                var view = fixture.colony.view(level);
                CompoundTag detail = fixture.living.reading(id, view);
                helper.assertValueEqual(detail.getInt("fatigue_max"), 2, "vigorous caps fatigue at two");
                helper.assertValueEqual(detail.getInt("fatigue"), 0, "a full schedule of three sleeps is enough");
                var gauge = (Line.Gauge) fixture.living.lookLines(id, view).get(1);
                helper.assertValueEqual(gauge.value(), 0, "the moon starts empty");
                helper.assertValueEqual(gauge.max(), 2, "the moon is full at two for a vigorous resident");
                level.setDayTime(24000);
                detail = fixture.living.reading(id, view);
                helper.assertValueEqual(detail.getInt("fatigue"), 1, "a missed night leaves one grade, capped");
                helper.assertValueEqual(detail.getInt("fatigue_max"), 2, "the cap remains two");

                long setup = 2 * 2400L;
                level.setDayTime(setup);
                helper.assertTrue(ResidentSchedules.create(fixture.colony, setup, "Sleepless").isEmpty(),
                    "a sleepless plan can be created");
                String plan = ResidentSchedules.latest(fixture.colony).ids().stream()
                    .filter(planId -> !planId.equals(SchedulePlan.STANDARD_ID)
                        && !planId.equals(SchedulePlan.BALANCED_ID))
                    .findFirst().orElseThrow();
                for (int slot : List.of(9, 8, 7)) {
                    helper.assertTrue(ResidentSchedules.setSlot(fixture.colony, setup, plan, slot,
                        ScheduleKind.WORK).isEmpty(), "sleep may be removed from the new plan");
                }
                helper.assertTrue(ResidentSchedules.assign(fixture.colony, setup, id, plan).isEmpty(),
                    "the plan can be assigned to the resident");
                level.setDayTime(3 * 2400L);
                detail = fixture.living.reading(id, view);
                helper.assertValueEqual(detail.getInt("sleep_slots"), 0, "the sleepless plan is in force");
                helper.assertValueEqual(detail.getInt("fatigue"), 2, "a missing full night reaches the cap of two");
                helper.assertValueEqual(detail.getInt("fatigue_max"), 2, "the cap stays two");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nightOwlAndEarlyBirdFollowTheHourAndRefreshTheCache(GameTestHelper helper) {
        atHour(helper, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(18000);
            Fixture owl = new Fixture(helper, true, 0);
            owl.hold();
            grantPerk(owl.body, PerkLibrary.NIGHT_OWL, 1);
            try {
                UUID id = owl.body.id();
                double atNight = owl.living.effects(id, level, owl.bed).value(Stats.WORK_SPEED);
                helper.assertTrue(Math.abs(atNight - 1.2) < 1e-9,
                    "night owl works faster at night: " + atNight);
                level.setDayTime(6000);
                double atDay = owl.living.effects(id, level, owl.bed).value(Stats.WORK_SPEED);
                helper.assertTrue(Math.abs(atDay - 1.0) < 1e-9,
                    "night owl gains nothing by day: " + atDay);
                level.setDayTime(18000);
                double again = owl.living.effects(id, level, owl.bed).value(Stats.WORK_SPEED);
                helper.assertTrue(Math.abs(again - 1.2) < 1e-9,
                    "the same tick's cache follows the hour: " + again);
            } finally {
                owl.close();
            }
            level.setDayTime(18000);
            Fixture bird = new Fixture(helper, true, 0);
            bird.hold();
            grantPerk(bird.body, PerkLibrary.EARLY_BIRD, 1);
            try {
                UUID id = bird.body.id();
                double atNight = bird.living.effects(id, level, bird.bed).value(Stats.WORK_SPEED);
                helper.assertTrue(Math.abs(atNight - 1.0) < 1e-9,
                    "early bird gains nothing at night: " + atNight);
                level.setDayTime(6000);
                double atDay = bird.living.effects(id, level, bird.bed).value(Stats.WORK_SPEED);
                helper.assertTrue(Math.abs(atDay - 1.2) < 1e-9,
                    "early bird works faster by day: " + atDay);
                level.setDayTime(18000);
                double again = bird.living.effects(id, level, bird.bed).value(Stats.WORK_SPEED);
                helper.assertTrue(Math.abs(again - 1.0) < 1e-9,
                    "the same tick's cache follows the hour: " + again);
            } finally {
                bird.close();
            }
        });
        helper.succeed();
    }

    private static void grantPerk(Body body, String id, int rank) {
        body.pack();
        CompoundTag saved = body.mob().saveWithoutId(new CompoundTag());
        CompoundTag attachments = saved.getCompound("neoforge:attachments");
        CompoundTag state = attachments.getCompound("folkways_core:body_state");
        CompoundTag perks = state.getCompound("Perks");
        CompoundTag library = new CompoundTag();
        library.putInt("xp", 0);
        library.putInt("labor_remainder", 0);
        library.putInt("level", rank);
        ListTag owned = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putString("id", id);
        entry.putInt("rank", rank);
        owned.add(entry);
        library.put("owned", owned);
        perks.put("library", library);
        state.put("Perks", perks);
        attachments.put("folkways_core:body_state", state);
        saved.put("neoforge:attachments", attachments);
        body.mob().load(saved);
    }

    private static final class SleepRun implements AutoCloseable {
        private final Fixture fixture;
        private final ServerLevel level;
        private final ColonyLabor labor;
        private final BodyRunner runner;
        private final Node sleep;
        private final BlockPos stand;

        SleepRun(GameTestHelper helper, int ticks, boolean walking) {
            fixture = new Fixture(helper, true, 0, 14, 0);
            level = helper.getLevel();
            BlockPos bed = helper.absolutePos(new BlockPos(1, 2, 1));
            stand = bed.east();
            level.setBlockAndUpdate(stand.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bed, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(bed.south(), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
            fixture.body.mob().moveTo(Vec3.atBottomCenterOf(walking ? bed.east(8) : stand));
            fixture.hold();
            ColonyData data = ColonyData.find(level.getServer(), fixture.colony.id()).orElseThrow();
            labor = new ColonyLabor(data, level.dimension());
            runner = new BodyRunner(fixture.body.id(), labor.execution());
            Urge urge = new Urge(LivingPresence.SLEEP, Urge.SPARE, true,
                () -> new SleepAction(fixture.living, level, bed, ticks));
            sleep = urge.take().get();
            helper.assertTrue(labor.execution().personal().ready(sleep, level), "sleep is ready");
            runner.offer(level, fixture.body, urge, sleep);
        }

        void tick(int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                labor.tick(runner, level, fixture.body);
            }
        }

        void skipNight(int ticks) {
            atHour(fixture.helper, () -> {
                long morning = 2L * SleepRhythm.DAY;
                level.setDayTime(morning - ticks);
                level.setDayTime(EventHooks.onSleepFinished(level, morning, level.getDayTime()));
            });
        }

        Urge eat() {
            fixture.body.pack().setItem(0, new ItemStack(Items.BREAD));
            InventoryObservations.publish(fixture.colony, level, Map.of(fixture.body.id(), fixture.body));
            // The meal is asked for in a work slot, where it waits behind work as a fallback; the runner is
            // handed it directly, so this still exercises what it did before schedules.
            Urge urge = noonMeal();
            Node meal = urge.take().get();
            fixture.helper.assertTrue(labor.execution().personal().ready(meal, level), "the meal is ready");
            runner.takeover(level, fixture.body, urge, meal);
            tick(1);
            fixture.helper.assertValueEqual(runner.suspendedNodes(), List.of(sleep), "eating suspends sleep");
            fixture.helper.assertFalse(fixture.body.mob().isSleeping(), "the resident gets out of bed to eat");
            return urge;
        }

        private Urge noonMeal() {
            long day = level.getDayTime();
            level.setDayTime(6000);
            try {
                fixture.living.urges(TestWorker.of(fixture.body), fixture.colony.view(level));
                return fixture.living.urges(TestWorker.of(fixture.body), fixture.colony.view(level)).stream()
                    .filter(offer -> offer.id().equals(LivingPresence.EAT)).findFirst().orElseThrow();
            } finally {
                level.setDayTime(day);
            }
        }

        void assertDisplayedFatigue(int expected) {
            UUID resident = fixture.body.id();
            var view = fixture.colony.view(level);
            var detail = fixture.living.reading(resident, view);
            fixture.helper.assertValueEqual(detail.getInt("fatigue"), expected,
                "detail reports the schedule's sleep deficit");
            var gauge = (Line.Gauge) fixture.living.lookLines(resident, view).get(1);
            fixture.helper.assertValueEqual(gauge.value(), expected, "the moon fills with the sleep deficit");
            fixture.helper.assertValueEqual(gauge.max(), ScheduleClock.MAX_SLEEP_SLOTS,
                "the moon is full at three sleep slots short");
        }

        long restedAt() {
            return fixture.living.mood(fixture.body.id()).since(Mood.Kind.RESTED);
        }

        @Override
        public void close() {
            runner.abandon();
            labor.close();
            fixture.close();
        }
    }

    private static Optional<Urge> sleep(GameTestHelper helper, boolean cycles, int dayTime, int apart) {
        helper.getLevel().setDayTime(dayTime);
        Fixture fixture = new Fixture(helper, cycles, apart);
        try {
            return fixture.sleep();
        } finally {
            fixture.close();
        }
    }

    private static int ticks(Urge urge) {
        return ((Workload.Once) urge.take().get().spec().workload()).baseTicks();
    }

    // The hour is moved and restored inside one synchronous call, so no other fixture sees it. Each fixture asks
    // for a day clock on its own colony and hands it back when it closes; the world's rule is never moved.
    private static void atHour(GameTestHelper helper, Runnable body) {
        ServerLevel level = helper.getLevel();
        long day = level.getDayTime();
        try {
            body.run();
        } finally {
            level.setDayTime(day);
        }
    }

    private static final class Fixture {
        private final Colony colony;
        private final Body body;
        private final LivingPresence living;
        private final GameTestHelper helper;
        private final DayClock clock;
        private final BlockPos bed;

        Fixture(GameTestHelper helper, boolean cycles, int apart) {
            this(helper, cycles, apart, 20, 5, true);
        }

        Fixture(GameTestHelper helper, boolean cycles, int apart, int food, int saturation) {
            this(helper, cycles, apart, food, saturation, true);
        }

        Fixture(GameTestHelper helper, boolean cycles, int apart, boolean hasBed) {
            this(helper, cycles, apart, 20, 5, hasBed);
        }

        Fixture(GameTestHelper helper, boolean cycles, int apart, int food, int saturation, boolean hasBed) {
            this.helper = helper;
            colony = Colonies.mint(helper.getLevel().getServer());
            clock = DayClock.of(colony, cycles);
            body = PersonBody.RESIDENT.get().create(helper.getLevel());
            bed = helper.absolutePos(new BlockPos(1, 2, 1));
            body.mob().moveTo(bed.east(apart).getCenter());
            UUID resident = body.resident().id();
            Writer bag = Writer.of(new LivingPresence(colony).save()).blob("pets",
                Writer.of().longValue("next_attempt", -1L).uuids("pets", List.of()).tag())
                .children("hunger", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .integer("FoodLevel", food).decimal("Saturation", saturation).decimal("Exhaustion", 0).tag());
            if (hasBed) {
                bag.children("claims", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .blob("bed", WorldPos.of(helper.getLevel(), bed).save()).tag());
            }
            colony.keep(LivingContent.ID, bag.tag());
            living = new LivingPresence(colony);
        }

        void hold() {
            ServerLevel level = helper.getLevel();
            level.addFreshEntity(body.mob());
            colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob()))
                .orElseThrow(() -> new IllegalStateException("could not enrol the test resident"));
            body.joinColony(colony.id());
            InventoryObservations.publish(colony, level, Map.of(body.id(), body));
        }

        Optional<Urge> sleep() {
            return living.urges(TestWorker.of(body), colony.view(helper.getLevel())).stream()
                .filter(urge -> urge.id().equals(LivingPresence.SLEEP)).findFirst();
        }

        /** The offer once a slot boundary has been answered: the first pass after the clock moves only cuts. */
        Optional<Urge> settledSleep() {
            sleep();
            return sleep();
        }

        /** Whether the resident is held out of labour by a reservation: an off-duty shift, or a slot with no work. */
        boolean offDuty() {
            return living.urges(TestWorker.of(body), colony.view(helper.getLevel())).stream()
                .anyMatch(Urge::reservation);
        }

        void close() {
            body.mob().discard();
            colony.raze();
            clock.close();
        }
    }
}
