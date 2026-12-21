package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.ColonyLabor;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.internal.BodyRunner;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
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
        // fixed block now, which no shift can move or shorten.
        clocked(helper, true, () -> {
            ServerLevel level = helper.getLevel();
            Fixture fixture = new Fixture(helper, 300, 0);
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
        clocked(helper, true, () -> {
            ServerLevel level = helper.getLevel();
            level.setDayTime(6000);
            Fixture fixture = new Fixture(helper, 300, 0);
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
    public static void aStoppedClockCannotLockOutAShift(GameTestHelper helper) {
        clocked(helper, false, () -> {
            Fixture fixture = new Fixture(helper, Rest.SLEEPY, 0);
            try {
                helper.getLevel().setDayTime(6000);
                fixture.living.setShift(fixture.body.id(), Optional.of(new WorkingHours(12500, 23500)));
                helper.assertTrue(fixture.living.onDuty(helper.getLevel(), fixture.body.id()), "no permanent time off");
                helper.assertTrue(fixture.sleep().isPresent(), "fatigue still triggers sleep");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theClockGatesBedtimeAndBoundsTheNight(GameTestHelper helper) {
        SleepRhythm noon = new SleepRhythm(true, 6000);
        SleepRhythm midnight = new SleepRhythm(true, 18000);
        SleepRhythm still = new SleepRhythm(false, 18000);
        helper.assertValueEqual(noon.holdAt(0), SleepRhythm.DAY_HOLD, "by day only exhaustion engages sleep");
        helper.assertValueEqual(midnight.holdAt(0), SleepRhythm.NIGHT_HOLD, "by night light wear engages sleep");
        helper.assertValueEqual(still.holdAt(0), Rest.SLEEPY, "a still clock keeps the old mark");
        helper.assertTrue(SleepRhythm.DAY_HOLD > Rest.SLEEPY
            && Rest.SLEEPY > SleepRhythm.NIGHT_HOLD, "night is easier than the old mark, day harder");
        helper.assertValueEqual(midnight.sleepTicks(0, 100), SleepRhythm.DAWN - 18000, "a night's sleep ends at dawn");
        helper.assertValueEqual(midnight.sleepTicks(0, 9000), 9000, "a night never cuts the wear short");
        helper.assertValueEqual(noon.sleepTicks(0, 100), 100, "a nap sleeps only the wear off");
        helper.assertValueEqual(still.sleepTicks(0, 100), 100, "a still clock never waits for dawn");
        helper.assertValueEqual(new SleepRhythm(true, 23000).sleepTicks(1000, 100), 100,
            "a walk ending after dawn is a nap");
        helper.assertValueEqual(new SleepRhythm(true, 24000 + 12000).sleepTicks(1000, 100),
            SleepRhythm.DAWN - 13000, "the night is read from the hour of arrival, whatever the day count");
        helper.assertTrue(new SleepRhythm(true, 12000).nightAt(1000) && !new SleepRhythm(true, 12000).nightAt(0),
            "a walk that ends after dusk counts as night");
        helper.assertValueEqual(SleepRhythm.lead(0), 0, "a resident at the bed needs no lead");
        helper.assertValueEqual(SleepRhythm.lead(100_000), SleepRhythm.MAX_LEAD, "the lead is capped");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void tiredResidentsWaitForNightButExhaustedOnesNap(GameTestHelper helper) {
        clocked(helper, true, () -> {
            helper.assertTrue(sleep(helper, 900, 6000, 0).isEmpty(), "tired but not exhausted waits out the day");
            int night = ticks(sleep(helper, 900, 18000, 0).orElseThrow(() -> new GameTestAssertException(
                "the same wear sleeps in the fixed block")));
            helper.assertValueEqual(night, 24000 - 18000, "the fixed block runs to the 06:00 day boundary");
            int nap = ticks(sleep(helper, Rest.SPENT, 6000, 0).orElseThrow(() -> new GameTestAssertException(
                "exhaustion naps by day")));
            helper.assertValueEqual(nap, Rest.SPENT * 30 / 6, "a nap sleeps only the wear off");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void farResidentsSetOffWithTheSleepBlock(GameTestHelper helper) {
        // Nothing brings the walk home forward: the block opens at 22:48 and the night is counted from there.
        clocked(helper, true, () -> {
            int dusk = SleepRhythm.DUSK - 500;
            helper.assertTrue(sleep(helper, 400, dusk, 0).isEmpty(), "a resident beside the bed waits for the block");
            helper.assertTrue(sleep(helper, 400, dusk, FAR).isEmpty(),
                "a resident far from the bed does not set off before the block either");
            int lead = SleepRhythm.lead(FAR);
            helper.assertTrue(lead > 500 && lead < SleepRhythm.MAX_LEAD,
                "the old rhythm would have brought this walk forward: " + lead);
            int night = ticks(sleep(helper, 400, 16800, FAR).orElseThrow(() -> new GameTestAssertException(
                "the block itself starts the walk home")));
            helper.assertValueEqual(night, 24000 - 16800, "the night is counted from the block, not from arrival");
            helper.assertValueEqual(night, ticks(sleep(helper, 400, 16800, 0).orElseThrow()),
                "the distance from the bed adds no lead");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anEngagedSleeperHoldsTheBlockUntilTheDayBoundary(GameTestHelper helper) {
        clocked(helper, true, () -> {
            Fixture fixture = new Fixture(helper, 300, 0);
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
    public static void aStillClockKeepsTheValueDrivenMark(GameTestHelper helper) {
        clocked(helper, false, () -> {
            helper.assertTrue(sleep(helper, Rest.SLEEPY - 100, 18000, 0).isEmpty(),
                "a frozen night does not lower the mark");
            int sleep = ticks(sleep(helper, Rest.SLEEPY, 6000, FAR).orElseThrow(() -> new GameTestAssertException(
                "a frozen day keeps the old mark")));
            helper.assertValueEqual(sleep, Rest.SLEEPY * 30 / 6, "a still clock sleeps only the wear off");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aNightBanksRestAndTheResidentSleepsAgainInTheNextBlock(GameTestHelper helper) {
        clocked(helper, true, () -> {
            helper.getLevel().setDayTime(16800);
            Fixture fixture = new Fixture(helper, Rest.SPENT, 0);
            Rest rest = new Rest();
            try {
                Urge sleep = fixture.sleep().orElseThrow();
                helper.assertValueEqual(ticks(sleep), 24000 - 16800, "the block runs to the day boundary");
                helper.assertTrue(fixture.living.slept(fixture.body.id(), ticks(sleep), helper.getLevel()),
                    "the scheduled night settles its full duration");
                int banked = fixture.living.tirednessOf(fixture.body.id()).orElseThrow();
                helper.assertTrue(banked < Rest.SLEEPY, "the block clears the sleepy mark: " + banked);
                var saved = fixture.living.save().getList("rest", 10).getCompound(0);
                rest.load(Reader.of(saved));
                helper.assertValueEqual(rest.tiredness(), banked, "banked rest survives loading");
                helper.getLevel().setDayTime(24000);
                helper.assertTrue(fixture.settledSleep().isEmpty(), "the day boundary clears the engaged sleep urge");
            } finally {
                fixture.close();
            }
            rest.awake(SleepRhythm.DAY - SleepRhythm.DAWN + SleepRhythm.DUSK);
            helper.assertTrue(sleep(helper, rest.tiredness(), 16800, 0).isPresent(),
                "a day awake still leaves the resident sleeping in the next block");
            helper.assertTrue(sleep(helper, rest.tiredness(), SleepRhythm.DUSK, 0).isEmpty(),
                "and not before the block opens");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void loadedTirednessStaysWithinItsBounds(GameTestHelper helper) {
        Rest rest = new Rest();
        rest.load(Reader.of(Writer.of().decimal("Tired", Rest.SPENT + 1).tag()));
        helper.assertValueEqual(rest.tiredness(), Rest.SPENT, "the load clamp respects exhaustion");
        rest.load(Reader.of(Writer.of().decimal("Tired", Rest.FLOOR - 1500).tag()));
        helper.assertValueEqual(rest.tiredness(), Rest.FLOOR, "an oversized bank from an older save shrinks to the floor");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void skippingTheNightWakesTheSleeperRestedButReadyForTheNextNight(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 10500, false)) {
            run.tick(100);
            run.assertDisplayedFatigue(784);
            helper.assertValueEqual(run.tiredness(), (float) Rest.SLEEPY, "reading the gauges does not settle sleep");
            run.skipNight(10900);
            run.assertDisplayedFatigue(Rest.FLOOR);
            run.tick(1);
            helper.assertValueEqual(run.runner.lastDone(), run.sleep, "the skipped night completes sleep");
            helper.assertFalse(run.fixture.body.mob().isSleeping(), "the resident gets up in the morning");
            run.assertDisplayedFatigue(Rest.FLOOR);
            helper.assertValueEqual(run.tiredness(), (float) Rest.FLOOR, "a skipped night banks no more than a slept one");
            Rest nextDay = new Rest();
            nextDay.load(Reader.of(run.fixture.living.save().getList("rest", 10).getCompound(0)));
            nextDay.awake(SleepRhythm.DUSK);
            clocked(helper, true, () -> {
                helper.assertTrue(sleep(helper, nextDay.tiredness(), 16800, 0).isPresent(),
                    "the resident goes to bed again in the next block");
                helper.assertTrue(sleep(helper, nextDay.tiredness(), SleepRhythm.DUSK, 0).isEmpty(),
                    "and not before the block opens");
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
            helper.assertValueEqual(run.tiredness(), Rest.SLEEPY - 8.0F, "all fifty ticks count once");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void interruptedSleepCreditsOnlyTheTicksInBed(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 100, false)) {
            Mood mood = run.fixture.living.mood(run.fixture.body.id());
            long rested = mood.since(Mood.Kind.RESTED);
            run.tick(11);
            helper.assertTrue(run.fixture.body.mob().isSleeping(), "the resident is lying in bed");
            run.runner.letGo(run.level, run.fixture.body);
            helper.assertTrue(Math.abs(run.tiredness() - (Rest.SLEEPY - 11 * (6.0 / 30.0) * 0.8)) < 0.0001,
                "the interrupted sleep credits exactly eleven ticks");
            helper.assertValueEqual(mood.since(Mood.Kind.RESTED), rested, "a short partial sleep does not refresh rested mood");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void eatingSuspendsSleepWithoutRestartingItsProgress(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 50, false)) {
            run.tick(17);
            run.assertDisplayedFatigue(797);
            run.eat();
            run.assertDisplayedFatigue(797);
            helper.assertValueEqual(run.tiredness(), (float) Rest.SLEEPY, "suspension does not settle sleep");
            run.tick(33);
            helper.assertTrue(run.fixture.body.pack().getItem(0).isEmpty(), "the resident finished eating");
            run.fixture.body.mob().moveTo(Vec3.atBottomCenterOf(run.stand));
            run.runner.resume(run.level, run.fixture.body);
            run.tick(33);
            helper.assertTrue(run.fixture.body.mob().isSleeping(), "the resumed resident is lying in bed");
            helper.assertValueEqual(run.tiredness(), (float) Rest.SLEEPY, "credit waits until completion");
            run.tick(1);
            helper.assertValueEqual(run.runner.lastDone(), run.sleep, "sleep finishes after fifty total ticks");
            helper.assertValueEqual(run.tiredness(), Rest.SLEEPY - 8.0F, "completion credits fifty outdoor sleep ticks once");
            helper.assertValueEqual(run.fixture.living.mood(run.fixture.body.id()).since(Mood.Kind.RESTED),
                run.level.getGameTime(), "full sleep refreshes rested mood");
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
            helper.assertValueEqual(run.tiredness(), Rest.SLEEPY - 1.6F, "revocation credits the suspended outdoor sleep");
            helper.assertValueEqual(run.fixture.living.mood(run.fixture.body.id()).since(Mood.Kind.RESTED),
                run.level.getGameTime(), "a quarter of the plan refreshes rested mood");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void droppingSleepOnTheWayToBedCreditsNothing(GameTestHelper helper) {
        try (SleepRun run = new SleepRun(helper, 50, true)) {
            helper.assertTrue(run.runner.approaching(run.sleep.id()), "the resident is approaching the bed");
            run.tick(3);
            helper.assertFalse(run.fixture.body.mob().isSleeping(), "the resident has yet to lie down");
            run.skipNight(9000);
            run.runner.letGo(run.level, run.fixture.body);
            helper.assertValueEqual(run.tiredness(), (float) Rest.SLEEPY, "approaching earns no sleep credit");
        }
        helper.succeed();
    }

    private static final class SleepRun implements AutoCloseable {
        private final Fixture fixture;
        private final ServerLevel level;
        private final ColonyLabor labor;
        private final BodyRunner runner;
        private final Node sleep;
        private final BlockPos stand;

        SleepRun(GameTestHelper helper, int ticks, boolean walking) {
            fixture = new Fixture(helper, Rest.SLEEPY, 0, 14, 0);
            level = helper.getLevel();
            BlockPos bed = helper.absolutePos(new BlockPos(1, 2, 1));
            stand = bed.east();
            level.setBlockAndUpdate(stand.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bed, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(bed.south(), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
            fixture.body.mob().moveTo(Vec3.atBottomCenterOf(walking ? bed.east(8) : stand));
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
            clocked(fixture.helper, true, () -> {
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
            Urge urge = clockedMeal();
            Node meal = urge.take().get();
            fixture.helper.assertTrue(labor.execution().personal().ready(meal, level), "the meal is ready");
            runner.takeover(level, fixture.body, urge, meal);
            tick(1);
            fixture.helper.assertValueEqual(runner.suspendedNodes(), List.of(sleep), "eating suspends sleep");
            fixture.helper.assertFalse(fixture.body.mob().isSleeping(), "the resident gets out of bed to eat");
            return urge;
        }

        private Urge clockedMeal() {
            GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
            boolean was = rule.get();
            long day = level.getDayTime();
            rule.set(true, level.getServer());
            level.setDayTime(6000);
            try {
                fixture.living.urges(TestWorker.of(fixture.body), fixture.colony.view(level));
                return fixture.living.urges(TestWorker.of(fixture.body), fixture.colony.view(level)).stream()
                    .filter(offer -> offer.id().equals(LivingPresence.EAT)).findFirst().orElseThrow();
            } finally {
                level.setDayTime(day);
                rule.set(was, level.getServer());
            }
        }

        void assertDisplayedFatigue(int expected) {
            UUID resident = fixture.body.id();
            var view = fixture.colony.view(level);
            var detail = fixture.living.reading(resident, view);
            fixture.helper.assertValueEqual(detail.getInt("fatigue"), expected, "detail includes pending sleep");
            var gauge = (Line.Gauge) fixture.living.lookLines(resident, view).get(1);
            fixture.helper.assertValueEqual(gauge.value(), Math.max(0, expected), "the moon fills with fatigue");
            fixture.helper.assertValueEqual(gauge.max(), Rest.SPENT, "the moon is full at exhaustion");
        }

        float tiredness() {
            return fixture.living.save().getList("rest", 10).getCompound(0).getFloat("Tired");
        }

        @Override
        public void close() {
            runner.abandon();
            labor.close();
            fixture.close();
        }
    }

    private static Optional<Urge> sleep(GameTestHelper helper, int tired, int dayTime, int apart) {
        helper.getLevel().setDayTime(dayTime);
        Fixture fixture = new Fixture(helper, tired, apart);
        try {
            return fixture.sleep();
        } finally {
            fixture.close();
        }
    }

    private static int ticks(Urge urge) {
        return ((Workload.Once) urge.take().get().spec().workload()).baseTicks();
    }

    // The clock is moved and restored inside one synchronous call, so no other fixture sees it.
    private static void clocked(GameTestHelper helper, boolean cycles, Runnable body) {
        ServerLevel level = helper.getLevel();
        GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean was = rule.get();
        long day = level.getDayTime();
        rule.set(cycles, level.getServer());
        try {
            body.run();
        } finally {
            level.setDayTime(day);
            rule.set(was, level.getServer());
        }
    }

    private static final class Fixture {
        private final Colony colony;
        private final Body body;
        private final LivingPresence living;
        private final GameTestHelper helper;

        Fixture(GameTestHelper helper, int tired, int apart) {
            this(helper, tired, apart, 20, 5);
        }

        Fixture(GameTestHelper helper, int tired, int apart, int food, int saturation) {
            this.helper = helper;
            colony = Colonies.mint(helper.getLevel().getServer());
            body = PersonBody.RESIDENT.get().create(helper.getLevel());
            BlockPos bed = helper.absolutePos(new BlockPos(1, 2, 1));
            body.mob().moveTo(bed.east(apart).getCenter());
            UUID resident = body.resident().id();
            colony.keep(LivingContent.ID, Writer.of(new LivingPresence(colony).save()).blob("pets",
                Writer.of().longValue("next_attempt", -1L).uuids("pets", List.of()).tag())
                .children("hunger", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .integer("FoodLevel", food).decimal("Saturation", saturation).decimal("Exhaustion", 0).tag())
                .children("rest", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .decimal("Tired", tired).tag())
                .children("claims", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .blob("bed", WorldPos.of(helper.getLevel(), bed).save()).tag()).tag());
            living = new LivingPresence(colony);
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
        }
    }
}
