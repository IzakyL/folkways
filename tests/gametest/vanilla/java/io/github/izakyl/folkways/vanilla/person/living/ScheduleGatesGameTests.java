package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.ColonyLabor;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.core.schedule.api.SchedulePlan;
import io.github.izakyl.folkways.core.testing.DayClock;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Ending;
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
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a resident's schedule asks of them, slot by slot: when work, leisure and sleep may start, that nothing
 * sets off early, that a slot boundary ends whatever was running, and that the night ends on the day boundary.
 */
@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ScheduleGatesGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ScheduleGatesGameTests.class);
    }

    // Acceptance 4: the standard day opens work at 06:00, leisure at 20:24 and sleep at 22:48, and the next
    // 06:00 gets the resident up again.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theStandardDayOpensWorkThenLeisureThenSleep(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            try {
                List<Urge> work = fixture.settled(0);
                helper.assertValueEqual(ScheduleGate.now(fixture.colony, fixture.level, fixture.body.resident())
                    .orElseThrow(), ScheduleKind.WORK, "06:00 is a work slot");
                helper.assertTrue(fixture.sleep(work).isEmpty(), "no sleep is asked for at 06:00");
                helper.assertFalse(work.stream().anyMatch(Urge::reservation), "a work slot keeps the resident in labour");
                Optional<Urge> idle = fixture.urge(work, Leisure.URGE);
                helper.assertTrue(idle.isPresent(), "a work slot with no work offers its leisure fallback");
                helper.assertValueEqual(idle.get().priority(), Urge.Priority.IDLE,
                    "the work-slot leisure fallback ranks below work");
                helper.assertFalse(idle.get().preempts(), "the work-slot leisure fallback never preempts work");

                List<Urge> leisure = fixture.settled(14400);
                helper.assertValueEqual(ScheduleGate.now(fixture.colony, fixture.level, fixture.body.resident())
                    .orElseThrow(), ScheduleKind.LEISURE, "20:24 is the leisure slot");
                helper.assertTrue(leisure.stream().anyMatch(Urge::reservation), "leisure takes no work");
                helper.assertTrue(fixture.urge(leisure, Leisure.URGE).isPresent(),
                    "leisure picks its activity only once the slot opens");

                List<Urge> night = fixture.settled(16800);
                helper.assertValueEqual(ScheduleGate.now(fixture.colony, fixture.level, fixture.body.resident())
                    .orElseThrow(), ScheduleKind.SLEEP, "22:48 opens the sleep block");
                helper.assertTrue(fixture.sleep(night).isPresent(), "the walk home starts with the sleep block");

                helper.assertTrue(fixture.sleep(fixture.settled(24000)).isEmpty(), "the resident gets up at 06:00");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 5: nothing sets off for the next slot's activity, and the walk-home lead never applies.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nothingSetsOffBeforeItsOwnSlot(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 24);
            try {
                helper.assertTrue(SleepRhythm.lead(24) > 0, "a far bed does have a lead under the old rhythm");
                helper.assertTrue(fixture.sleep(fixture.settled(12000)).isEmpty(),
                    "a work slot never starts the walk home, however far the bed");
                helper.assertTrue(fixture.sleep(fixture.settled(14400)).isEmpty(),
                    "the leisure slot does not walk home either");
                helper.assertTrue(fixture.sleep(fixture.settled(16000)).isEmpty(),
                    "the last ticks of leisure still do not walk home");
                helper.assertTrue(fixture.sleep(fixture.settled(16800)).isPresent(),
                    "the sleep block itself starts the walk");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 6: a slot boundary ends whatever was running, and the next slot starts from where they stand.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aSlotBoundaryEndsWhateverWasRunning(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            try {
                List<Urge> before = fixture.settled(0);
                helper.assertFalse(before.stream().anyMatch(Urge::reservation), "the first slot runs without a cut");
                List<Urge> edge = fixture.first(2400);
                helper.assertFalse(edge.isEmpty(), "the boundary still answers");
                helper.assertTrue(edge.stream().allMatch(Urge::reservation),
                    "the first pass of the new slot offers no activity at all: the last slot's is over");
                List<Urge> after = fixture.offers();
                helper.assertFalse(after.stream().allMatch(Urge::reservation),
                    "the new slot picks again once the boundary has passed");
                helper.assertTrue(fixture.first(4800).stream().allMatch(Urge::reservation),
                    "a work slot ending on another work slot cuts just the same");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 8: with work on offer a resident neither eats, drinks nor takes a short break; only the
    // survival valves still cut in.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void workOffersNoMealLeisureOrShortBreak(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 14, 0);
            try {
                fixture.body.pack().setItem(0, new ItemStack(Items.BREAD));
                InventoryObservations.publish(fixture.colony, fixture.level, Map.of(fixture.body.id(), fixture.body));
                List<Urge> work = fixture.settled(2400);
                Optional<Urge> meal = fixture.urge(work, LivingPresence.EAT);
                helper.assertTrue(meal.isPresent(), "a hungry resident in a work slot still has a meal to take");
                helper.assertValueEqual(meal.get().priority(), Urge.Priority.IDLE,
                    "the meal waits behind work as a fallback");
                helper.assertFalse(meal.get().preempts(), "an ordinary meal never cuts into work");

                List<Urge> night = fixture.settled(18000);
                helper.assertTrue(fixture.urge(night, LivingPresence.EAT).isEmpty(),
                    "the sleep block arranges no meal");
                helper.assertTrue(fixture.urge(night, Leisure.URGE).isEmpty(),
                    "the sleep block takes no active leisure");

                Fixture starving = new Fixture(helper, 3, 0);
                try {
                    starving.body.pack().setItem(0, new ItemStack(Items.BREAD));
                    InventoryObservations.publish(starving.colony, starving.level,
                        Map.of(starving.body.id(), starving.body));
                    Optional<Urge> dire = starving.urge(starving.settled(18000), LivingPresence.EAT);
                    helper.assertTrue(dire.isPresent(), "critical hunger still breaks the night");
                    helper.assertTrue(dire.get().preempts(), "the safety valve keeps its teeth");
                } finally {
                    starving.close();
                }
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 9 and 9.3: a work slot with no suitable work falls back to leisure, and stays a work slot.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aWorkSlotWithNoWorkFallsBackToLeisure(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            try {
                List<Urge> work = fixture.settled(2400);
                Optional<Urge> stroll = fixture.urge(work, Leisure.URGE);
                helper.assertTrue(stroll.isPresent(), "no suitable work means leisure, not standing idle");
                helper.assertValueEqual(stroll.get().priority(), Urge.Priority.IDLE,
                    "the fallback ranks below work, so work wins as soon as there is some");
                helper.assertFalse(stroll.get().preempts(), "a fallback never preempts");
                helper.assertValueEqual(ScheduleGate.now(fixture.colony, fixture.level, fixture.body.resident())
                    .orElseThrow(), ScheduleKind.WORK, "the fallback does not rewrite the slot");
                helper.assertTrue(fixture.sleep(work).isEmpty(), "the fallback is not a nap");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 9.4: a fallback walk ends at the slot boundary like any other activity.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aFallbackEndsAtTheSlotBoundary(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            try {
                helper.assertTrue(fixture.urge(fixture.settled(2400), Leisure.URGE).isPresent(),
                    "the fallback is running in the work slot");
                helper.assertTrue(fixture.first(4800).stream().allMatch(Urge::reservation),
                    "the fallback ends with the slot it started in");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 10: the fixed sleep block takes no work, no active leisure and no meal, and runs to the day
    // boundary.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theSleepBlockTakesNoWorkLeisureOrMeal(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            try {
                List<Urge> night = fixture.settled(16800);
                helper.assertTrue(night.stream().anyMatch(Urge::reservation), "the sleep block takes no work");
                helper.assertTrue(fixture.urge(night, Leisure.URGE).isEmpty(), "the sleep block takes no leisure");
                helper.assertTrue(fixture.urge(night, LivingPresence.EAT).isEmpty(), "the sleep block arranges no meal");
                Urge sleep = fixture.sleep(night).orElseThrow();
                helper.assertValueEqual(ticks(sleep), 24000 - 16800, "the night runs to the 06:00 day boundary");
                helper.assertTrue(fixture.sleep(fixture.settled(21600)).isPresent(),
                    "the schedule keeps its sleep block whenever the slot opens");
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
    }

    // Acceptance 11: a player sleeping through the night ends the resident's sleep at 06:00, and no slot is
    // replayed.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void skippingTheNightEndsTheSleepAtSix(GameTestHelper helper) {
        atHour(helper, () -> {
            try (Sleeper sleeper = new Sleeper(helper)) {
                sleeper.lieDown(helper, 18000);
                long morning = 24000L;
                sleeper.level.setDayTime(morning - 100);
                sleeper.level.setDayTime(EventHooks.onSleepFinished(sleeper.level, morning,
                    sleeper.level.getDayTime()));
                helper.assertValueEqual(ScheduleGate.now(sleeper.colony, sleeper.level, sleeper.body.resident())
                    .orElseThrow(), ScheduleKind.WORK, "the skip lands on slot 0");
                sleeper.interrupt();
                helper.assertFalse(sleeper.body.mob().isSleeping(), "the sleep ends with the skipped night");
                helper.assertTrue(sleeper.sleep(sleeper.settled(24000)).isEmpty(),
                    "no sleep node is left over into the work slot");
            }
        });
        helper.succeed();
    }

    // Acceptance 12: a command that jumps the clock is judged by the slot the clock now reads, and leaves no
    // sleep node behind.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aCommandTimeJumpLeavesNoSleepBehind(GameTestHelper helper) {
        atHour(helper, () -> {
            try (Sleeper sleeper = new Sleeper(helper)) {
                sleeper.lieDown(helper, 18000);
                sleeper.level.setDayTime(6000);
                helper.assertValueEqual(ScheduleGate.now(sleeper.colony, sleeper.level, sleeper.body.resident())
                    .orElseThrow(), ScheduleKind.WORK, "the clock now reads a work slot");
                sleeper.interrupt();
                helper.assertFalse(sleeper.body.mob().isSleeping(), "the jumped clock does not leave a sleeper");
                helper.assertTrue(sleeper.sleep(sleeper.settled(6000)).isEmpty(),
                    "no sleep node survives the jump");
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aWrappedSleepRunContinuesAcrossNeighbouringSlotsAndTheDayBoundary(GameTestHelper helper) {
        atHour(helper, () -> {
            try (Sleeper sleeper = new Sleeper(helper)) {
                long setup = 2 * 2400L;
                sleeper.level.setDayTime(setup);
                for (int slot : List.of(7, 8)) {
                    helper.assertTrue(ResidentSchedules.setSlot(sleeper.colony, setup,
                        SchedulePlan.STANDARD_ID, slot, ScheduleKind.WORK).isEmpty(),
                        "the old sleep slots may become work");
                }
                for (int slot : List.of(0, 1)) {
                    helper.assertTrue(ResidentSchedules.setSlot(sleeper.colony, setup,
                        SchedulePlan.STANDARD_ID, slot, ScheduleKind.SLEEP).isEmpty(),
                        "sleep may wrap into the next day's first slots");
                }
                Urge sleep = sleeper.sleep(sleeper.settled(9 * 2400L)).orElseThrow();
                helper.assertValueEqual(ticks(sleep), 7200, "the wrapped run lasts through slots 9, 0 and 1");
                Node night = sleep.take().get();
                helper.assertTrue(sleeper.labor.execution().personal().ready(night, sleeper.level),
                    "the wrapped sleep is ready");
                sleeper.runner.offer(sleeper.level, sleeper.body, sleep, night);
                for (int tick = 0; tick < 40; tick++) {
                    sleeper.labor.tick(sleeper.runner, sleeper.level, sleeper.body);
                }
                helper.assertTrue(sleeper.body.mob().isSleeping(), "the resident lies down in slot 9");

                sleeper.level.setDayTime(24000L);
                List<Urge> afterBoundary = sleeper.offers();
                Urge still = sleeper.sleep(afterBoundary).orElseThrow();
                helper.assertValueEqual(ticks(still), 4800, "the remaining sleep runs to slot 2");
                for (int tick = 0; tick < 20; tick++) {
                    sleeper.labor.tick(sleeper.runner, sleeper.level, sleeper.body);
                }
                helper.assertTrue(sleeper.body.mob().isSleeping(),
                    "the sleeper is not cut at the neighbouring slot or the day boundary");
                helper.assertFalse(sleeper.living.mood(sleeper.body.id()).has(Mood.Kind.RESTED),
                    "no rested mood is granted before the night completes");
            }
        });
        helper.succeed();
    }

    // Acceptance 13: leisure is the existing system, and the resident's own Mood.leisure is what moves.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void leisureRunsTheExistingActivitiesAndMovesTheSameMood(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            ColonyData data = ColonyData.find(fixture.level.getServer(), fixture.colony.id()).orElseThrow();
            ColonyLabor labor = new ColonyLabor(data, fixture.level.dimension());
            BodyRunner runner = new BodyRunner(fixture.body.id(), labor.execution());
            try {
                Urge stroll = fixture.urge(fixture.settled(14400), Leisure.URGE).orElseThrow();
                helper.assertValueEqual(stroll.id(), Leisure.URGE, "leisure is the existing urge");
                Node activity = stroll.take().get();
                // A leisure action may choose a spot away from where the resident stands; start the resident there
                // so the activity's own holding begins immediately instead of depending on a random walk target.
                BlockPos site = activity.spec().site().cell();
                fixture.body.mob().moveTo(site.getX() + 0.5, site.getY(), site.getZ() + 0.5);
                helper.assertTrue(labor.execution().personal().ready(activity, fixture.level), "the activity is ready");
                double before = fixture.living.mood(fixture.body.id()).leisure;
                runner.offer(fixture.level, fixture.body, stroll, activity);
                for (int tick = 0; tick < 20; tick++) {
                    labor.tick(runner, fixture.level, fixture.body);
                }
                helper.assertTrue(fixture.living.mood(fixture.body.id()).leisure > before,
                    "the resident's own Mood.leisure moves with the activity");
            } finally {
                runner.abandon();
                labor.close();
                fixture.close();
            }
        });
        helper.succeed();
    }

    // A leisure slot never falls through: even after an activity ends into its retry cooldown, the slot offers
    // another registered leisure action at once.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void leisureSlotAlwaysOffersALeisureAction(GameTestHelper helper) {
        atHour(helper, () -> {
            Fixture fixture = new Fixture(helper, 20, 0);
            try {
                Urge first = fixture.urge(fixture.settled(14400), Leisure.URGE).orElseThrow();
                Node finished = first.take().get();
                finished.ended(fixture.level, Ending.DROPPED);
                Urge next = fixture.urge(fixture.offers(), Leisure.URGE).orElseThrow();
                Node activity = next.take().get();
                String path = activity.spec().doing().getPath();
                helper.assertTrue(Set.of("petting", "strolling", "relaxing").contains(path),
                    "leisure offers a registered leisure action: " + path);
            } finally {
                fixture.close();
            }
        });
        helper.succeed();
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

    /** A resident with a bed and a night to sleep in, and the labour that would end that sleep at a boundary. */
    private static final class Sleeper implements AutoCloseable {
        final ServerLevel level;
        final Colony colony;
        final Body body;
        final LivingPresence living;
        final ColonyLabor labor;
        final BodyRunner runner;
        private final DayClock clock;

        Sleeper(GameTestHelper helper) {
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            clock = DayClock.of(colony, true);
            body = PersonBody.RESIDENT.get().create(level);
            BlockPos bed = helper.absolutePos(new BlockPos(1, 2, 1));
            level.setBlockAndUpdate(bed.east().below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bed, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(bed.south(), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
            body.mob().moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(bed.east()));
            UUID resident = body.resident().id();
            colony.keep(LivingContent.ID, Writer.of(new LivingPresence(colony).save()).blob("pets",
                Writer.of().longValue("next_attempt", -1L).uuids("pets", List.of()).tag())
                .children("claims", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .blob("bed", WorldPos.of(level, bed).save()).tag()).tag());
            living = new LivingPresence(colony);
            ColonyData data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            labor = new ColonyLabor(data, level.dimension());
            runner = new BodyRunner(body.id(), labor.execution());
        }

        List<Urge> offers() {
            return living.urges(TestWorker.of(body), colony.view(level));
        }

        /** The offer as the slot leaves it: one pass for the boundary, one for the slot itself. */
        List<Urge> settled(long dayTime) {
            level.setDayTime(dayTime);
            offers();
            return offers();
        }

        Optional<Urge> sleep(List<Urge> offered) {
            return offered.stream().filter(urge -> urge.id().equals(LivingPresence.SLEEP)).findFirst();
        }

        /** Puts the resident to bed in the block that opens at this day time. */
        void lieDown(GameTestHelper helper, long dayTime) {
            Urge sleep = sleep(settled(dayTime)).orElseThrow();
            Node night = sleep.take().get();
            helper.assertTrue(labor.execution().personal().ready(night, level), "sleep is ready");
            runner.offer(level, body, sleep, night);
            for (int tick = 0; tick < 40; tick++) {
                labor.tick(runner, level, body);
            }
            helper.assertTrue(body.mob().isSleeping(), "the resident lies down in the block");
        }

        void interrupt() {
            try {
                var method = ColonyLabor.class.getDeclaredMethod("interrupt", ServerLevel.class, ColonyView.class,
                    Body.class, BodyRunner.class);
                method.setAccessible(true);
                method.invoke(labor, level, colony.view(level), body, runner);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("could not interrupt the sleeper", failure);
            }
        }

        @Override
        public void close() {
            runner.abandon();
            labor.close();
            body.mob().discard();
            colony.raze();
            clock.close();
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final Colony colony;
        private final Body body;
        private final LivingPresence living;
        private final DayClock clock;

        Fixture(GameTestHelper helper, int food, int apart) {
            this.helper = helper;
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            clock = DayClock.of(colony, true);
            body = PersonBody.RESIDENT.get().create(level);
            BlockPos bed = helper.absolutePos(new BlockPos(1, 2, 1));
            level.setBlockAndUpdate(bed.east().below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bed, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(bed.south(), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
            body.mob().moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(bed.east(apart)));
            UUID resident = body.resident().id();
            colony.keep(LivingContent.ID, Writer.of(new LivingPresence(colony).save()).blob("pets",
                Writer.of().longValue("next_attempt", -1L).uuids("pets", List.of()).tag())
                .children("hunger", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .integer("FoodLevel", food).decimal("Saturation", 5).decimal("Exhaustion", 0).tag())
                .children("claims", List.of(resident), id -> Writer.of().uuid("resident", id)
                    .blob("bed", WorldPos.of(level, bed).save()).tag()).tag());
            living = new LivingPresence(colony);
            level.addFreshEntity(body.mob());
            colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow(
                () -> new IllegalStateException("could not enrol the test resident"));
            body.joinColony(colony.id());
            InventoryObservations.publish(colony, level, Map.of(body.id(), body));
        }

        List<Urge> offers() {
            return living.urges(TestWorker.of(body), colony.view(level));
        }

        /** The offer as the slot leaves it: one pass for the boundary, one for the slot itself. */
        List<Urge> settled(long dayTime) {
            level.setDayTime(dayTime);
            offers();
            return offers();
        }

        /** The very first offer after the clock moves, which is where a boundary cuts. */
        List<Urge> first(long dayTime) {
            level.setDayTime(dayTime);
            return offers();
        }

        Optional<Urge> urge(List<Urge> offered, ResourceLocation id) {
            return offered.stream().filter(urge -> urge.id().equals(id)).findFirst();
        }

        Optional<Urge> sleep(List<Urge> offered) {
            return urge(offered, LivingPresence.SLEEP);
        }

        @Override
        public void close() {
            body.mob().discard();
            colony.raze();
            clock.close();
        }
    }
}
