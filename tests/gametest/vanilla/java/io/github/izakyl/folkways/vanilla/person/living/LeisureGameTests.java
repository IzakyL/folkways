package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonySnapshot;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts;
import io.github.izakyl.folkways.core.plan.internal.PlanningFixture;
import io.github.izakyl.folkways.core.plan.internal.Shown;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.ColonyLabor;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.internal.BodyRunner;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class LeisureGameTests {
    @SubscribeEvent public static void register(RegisterGameTestsEvent event) { event.register(LeisureGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void activityChoiceUsesTwoOptions(GameTestHelper helper) {
        var level = helper.getLevel();
        for (long seed = 0; seed < 64; seed++) {
            var original = net.minecraft.util.RandomSource.create(seed);
            int expected = original.nextInt(2);
            long next = original.nextLong();
            level.random.setSeed(seed);
            helper.assertValueEqual(Leisure.firstActivity(level), expected, "neutral choice");
            helper.assertValueEqual(level.random.nextLong(), next, "neutral choice preserves random consumption");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void leisureNeverCrossesThePastureBoundary(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        LivingPresence living = new LivingPresence(colony);
        for (BlockPos floor : BlockPos.betweenClosed(new BlockPos(0, 0, 0), new BlockPos(16, 0, 8))) {
            helper.setBlock(floor, Blocks.STONE);
        }
        var pen = new AABB(helper.absolutePos(new BlockPos(6, 0, 0))).minmax(
            new AABB(helper.absolutePos(new BlockPos(10, 0, 8)))).expandTowards(0, 4, 0);
        ZoneDrafts.zone(level, colony, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "pasture"),
            helper.absolutePos(new BlockPos(6, 0, 0)), helper.absolutePos(new BlockPos(10, 0, 8)),
            ColonySettings.empty().with("animal",
                new ColonySettings.Value.Choice(ResourceLocation.withDefaultNamespace("sheep")))).orElseThrow();
        ResidentEntity outside = person(level, helper.absolutePos(new BlockPos(4, 1, 4)));
        ResidentEntity inside = person(level, helper.absolutePos(new BlockPos(8, 1, 4)));
        Parrot pet = EntityType.PARROT.create(level);
        pet.getPersistentData().putUUID("folkways_colony_pet", colony.id());
        pet.setNoAi(true);
        pet.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 1, 2))));
        level.addFreshEntity(pet);
        try {
            int strolls = 0;
            boolean petted = false;
            for (ResidentEntity actor : List.of(outside, inside)) {
                for (int i = 0; i < 100; i++) {
                    // A new scheduler each time, free of the last activity's retry delay.
                    Leisure leisure = new Leisure(colony, living);
                    Node action = leisure.urge(TestWorker.of(actor).effects(Effects.NONE), colony.view(level))
                        .orElseThrow().take().get();
                    BlockPos at = action.spec().site().where().block(level);
                    helper.assertValueEqual(pen.contains(at.getCenter()), actor == inside, "side of the fence at " + at);
                    helper.assertTrue(at.getX() <= helper.absolutePos(new BlockPos(10, 0, 0)).getX(),
                        "no stroll leads through the pasture to its far side");
                    boolean petting = action.spec().doing().getPath().equals("petting");
                    helper.assertFalse(petting && actor == outside, "the pet in the pasture is left alone from outside");
                    petted |= petting;
                    strolls += at.equals(actor.blockPosition()) ? 0 : 1;
                    action.ended(level, Ending.DROPPED);
                }
            }
            helper.assertTrue(strolls > 100 && petted, "residents still stroll and play on their own side");
        } finally { outside.discard(); inside.discard(); pet.discard(); colony.raze(); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void residentsCanEnjoyColonyParrotsButRespectAnotherOwnersPet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        LivingPresence living = new LivingPresence(colony);
        Leisure leisure = new Leisure(colony, living);
        BlockPos at = helper.absolutePos(new BlockPos(4, 2, 4));
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        ResidentEntity actor = person(level, at);
        Parrot pet = EntityType.PARROT.create(level);
        pet.getPersistentData().putUUID("folkways_colony_pet", colony.id());
        pet.setNoAi(true);
        pet.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 1.5);
        level.addFreshEntity(pet);
        try {
            seedChoice(level, 0);
            TestWorker who = TestWorker.of(actor).effects(Effects.NONE);
            Node action = leisure.urge(who, colony.view(level)).orElseThrow().take().get();
            helper.assertTrue(action.spec().doing().getPath().equals("petting"), "untamed colony parrot can be enjoyed");
            double before = living.mood(actor.getUUID()).leisure;
            for (int i = 0; i < 100; i++) {
                helper.assertTrue(((Workload.Continuous) action.spec().workload()).holds(level, who), "parrot interaction continues");
            }
            helper.assertTrue(living.mood(actor.getUUID()).leisure > before, "parrot restores recreation");
            action.ended(level, Ending.DROPPED);
            pet.setTame(true, true);
            pet.setOwnerUUID(UUID.randomUUID());
            // Use a new scheduler so the previous activity's retry delay does not mask the ownership check.
            leisure = new Leisure(colony, living);
            seedChoice(level, 0);
            Node other = leisure.urge(who, colony.view(level)).orElseThrow().take().get();
            helper.assertFalse(other.spec().doing().getPath().equals("petting"), "adoption by another owner takes priority over colony origin");
            other.ended(level, Ending.DROPPED);
        } finally { actor.discard(); pet.discard(); leisure.clear(); colony.raze(); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void pettingRecoversGraduallyAndCancellationReleasesThePet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        UUID owner = UUID.randomUUID(); Charters.keep(colony, Charter.founded("pets", owner));
        LivingPresence living = new LivingPresence(colony);
        Leisure leisure = new Leisure(colony, living);
        BlockPos at = helper.absolutePos(new BlockPos(4, 2, 4));
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        ResidentEntity actor = person(level, at);
        ResidentEntity other = person(level, at.east(2));
        Wolf pet = EntityType.WOLF.create(level);
        pet.setTame(true, true); pet.setOwnerUUID(owner); pet.setOrderedToSit(true); pet.setNoAi(true);
        pet.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 1.5); level.addFreshEntity(pet);
        try {
            seedChoice(level, 0);
            TestWorker who = TestWorker.of(actor).effects(Effects.NONE);
            Node action = leisure.urge(who, colony.view(level)).orElseThrow().take().get();
            helper.assertTrue(action.spec().doing().getPath().equals("petting"), "member's wolf is chosen");
            action.spec().gesture().perform(actor, 0, actor.blockPosition());
            helper.assertValueEqual(actor.leisureMotion(), "petting", "dedicated synchronized motion");
            helper.assertFalse(actor.swinging, "petting never uses the attack swing");
            double before = living.mood(actor.getUUID()).leisure;
            for (int i = 0; i < 100; i++) {
                helper.assertTrue(((Workload.Continuous) action.spec().workload()).holds(level, who), "interaction remains available");
            }
            helper.assertTrue(living.mood(actor.getUUID()).leisure > before + 4.9, "partial interaction restores entertainment");
            helper.assertTrue(pet.isOrderedToSit(), "owner's sit order is preserved");
            seedChoice(level, 0);
            Node blocked = leisure.urge(TestWorker.of(other).effects(Effects.NONE), colony.view(level)).orElseThrow().take().get();
            helper.assertFalse(blocked.spec().doing().getPath().equals("petting"), "one resident per pet");
            blocked.ended(level, Ending.DROPPED);
            action.spec().gesture().release(actor); action.released(level, who, Ending.DROPPED);
            helper.assertValueEqual(actor.leisureMotion(), "", "cancellation clears the motion");
            helper.assertTrue(living.mood(actor.getUUID()).leisure > before, "cancellation keeps recovery");
            // A fresh resident can reserve the pet after the original interaction is cancelled.
            ResidentEntity third = person(level, at.west(2));
            try {
                seedChoice(level, 0);
                Node next = leisure.urge(TestWorker.of(third).effects(Effects.NONE), colony.view(level)).orElseThrow().take().get();
                helper.assertTrue(next.spec().doing().getPath().equals("petting"), "reservation released");
                next.ended(level, Ending.DROPPED);
            } finally { third.discard(); }
        } finally { actor.discard(); other.discard(); pet.discard(); leisure.clear(); colony.raze(); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void routedWorkDoesNotInterruptARestBreak(GameTestHelper helper) {
        // A world that keeps no day clock is left to the rules it had: an exhausted resident still takes a
        // short break, and routed work waits behind it.
        try (RoutedLeisure h = new RoutedLeisure(helper, false)) {
            clocked(h.level, false, 6000, () -> {
                LivingPresence living = h.colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
                Mood mood = living.assignMood(h.actor.id());
                mood.leisure = 10;
                mood.nextBreak = h.level.getGameTime();
                Node job = h.queue(h.actor, h.runner);
                h.interrupt(h.actor, h.runner);
                helper.assertValueEqual(h.runner.ownUrge().orElseThrow(), Leisure.URGE,
                    "the exhausted resident takes a break with ready work on the route");
                Node breakActivity = h.runner.interruptedWork().orElseThrow();
                h.interrupt(h.actor, h.runner);
                h.labor.tick(h.runner, h.level, h.actor);
                helper.assertTrue(h.runner.softPreempt().isEmpty(), "routed work does not preempt the break");
                helper.assertValueEqual(h.runner.interruptedWork().orElseThrow().id(), breakActivity.id(),
                    "the same break is still running");
                helper.assertValueEqual(h.runner.queued(), List.of(job.id()), "work stays queued for after the break");
            });
        }
        // With a day clock a work slot that has ready work takes no short break at all: the break waits at the
        // back as a fallback, and the resident works.
        try (RoutedLeisure h = new RoutedLeisure(helper, false)) {
            clocked(h.level, true, 6000, () -> {
                LivingPresence living = h.colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
                Mood mood = living.assignMood(h.actor.id());
                mood.leisure = 10;
                mood.nextBreak = h.level.getGameTime();
                Node job = h.queue(h.actor, h.runner);
                h.interrupt(h.actor, h.runner);
                helper.assertTrue(h.runner.ownUrge().isEmpty(),
                    "ready work in a work slot is not traded for a short break");
                h.labor.tick(h.runner, h.level, h.actor);
                helper.assertValueEqual(h.runner.holding().orElseThrow(), job.id(), "the resident works instead");
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void workSlotLeisureFallbackYieldsImmediatelyWhenWorkAppears(GameTestHelper helper) {
        try (RoutedLeisure h = new RoutedLeisure(helper, false)) {
            clocked(h.level, true, 6000, () -> {
                LivingPresence living = h.colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
                List<Urge> offered = living.urges(TestWorker.of(h.actor), h.view);
                Urge fallback = offered.stream().filter(urge -> urge.id().equals(Leisure.URGE)).findFirst().orElseThrow();
                helper.assertValueEqual(fallback.priority(), Urge.Priority.IDLE,
                    "the work-slot leisure fallback ranks below work");
                helper.assertFalse(fallback.preempts(), "the work-slot leisure fallback never preempts work");

                h.interrupt(h.actor, h.runner);
                helper.assertValueEqual(h.runner.ownUrge().orElseThrow(), Leisure.URGE,
                    "with no work to do the resident starts the leisure fallback");
                helper.assertTrue(h.runner.runningIdleUrge(), "the fallback is an IDLE urge");
                for (int i = 0; i < 5; i++) {
                    h.labor.tick(h.runner, h.level, h.actor);
                }
                helper.assertValueEqual(h.runner.ownUrge().orElseThrow(), Leisure.URGE,
                    "the fallback leisure keeps running while no work is routed");
                Node leisure = h.runner.interruptedWork().orElseThrow();

                Node job = h.queue(h.actor, h.runner);
                h.interrupt(h.actor, h.runner);
                helper.assertTrue(h.runner.softPreempt().isPresent(),
                    "ready work asks the fallback leisure to yield in the same pass");
                int ticks = 0;
                while (h.runner.holding().isEmpty() && ticks < 20) {
                    ticks++;
                    h.labor.tick(h.runner, h.level, h.actor);
                }
                helper.assertTrue(ticks <= 1, "work starts on the first tick after it appears, took " + ticks);
                helper.assertValueEqual(h.runner.holding().orElseThrow(), job.id(), "the work is in hand");
                helper.assertTrue(h.runner.ownUrge().isEmpty(), "the fallback leisure ended as the work began");
                helper.assertFalse(h.runner.runningIdleUrge(), "no idle urge remains");
                helper.assertTrue(h.runner.softPreempt().isEmpty(), "the yield completed within the tick");
                helper.assertFalse(h.runner.interruptedWork().filter(leisure::equals).isPresent(),
                    "the leisure action was dropped, not kept alongside the work");
                helper.assertTrue(h.runner.suspendedNodes().stream().noneMatch(node -> node.id().equals(leisure.id())),
                    "the fallback leisure was not suspended behind the work");
            });
        }
        helper.succeed();
    }

    // The clock is moved and restored inside one synchronous call, so no other fixture sees it.
    private static void clocked(ServerLevel level, boolean cycles, long dayTime, Runnable body) {
        GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean was = rule.get();
        long day = level.getDayTime();
        rule.set(cycles, level.getServer());
        level.setDayTime(dayTime);
        try {
            body.run();
        } finally {
            level.setDayTime(day);
            rule.set(was, level.getServer());
        }
    }

    private static final class RoutedLeisure implements AutoCloseable {
        final ServerLevel level;
        final Colony colony;
        final ColonyLabor labor;
        final ColonyView view;
        final ResidentEntity actor, peer;
        final BodyRunner runner, partner;

        RoutedLeisure(GameTestHelper helper, boolean chat) {
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            ColonyData data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            labor = new ColonyLabor(data, level.dimension());
            BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
            for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(4, -1, 2))) {
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            }
            actor = person(level, at);
            runner = enroll(actor);
            peer = chat ? person(level, at.east(2)) : null;
            partner = chat ? enroll(peer) : null;
            view = ColonySnapshot.of(data, level);
        }

        BodyRunner enroll(ResidentEntity person) {
            colony.hold(PersonContent.ID, Claimed.Entity.of(person)).orElseThrow();
            person.joinColony(colony.id());
            return new BodyRunner(person.id(), labor.execution());
        }

        void interrupt(ResidentEntity person, BodyRunner runner) {
            try {
                var method = ColonyLabor.class.getDeclaredMethod("interrupt", ServerLevel.class, ColonyView.class,
                    Body.class, BodyRunner.class);
                method.setAccessible(true);
                method.invoke(labor, level, view, person, runner);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("could not interrupt the runner", failure);
            }
        }

        Node queue(ResidentEntity person, BodyRunner runner) {
            Node job = new Node() {
                final NodeSpec spec = NodeSpec.of(UUID.randomUUID(), LivingContent.ID, WorkSite.on(person),
                    Stances.WHEREVER, Workload.Once.of(1000)).done();
                public NodeSpec spec() { return spec; }
                public Outcome commit(ServerLevel level, Worker worker) { return Outcome.done(); }
            };
            PlanningFixture.apply(labor, level, List.of(), Shown.delta(job));
            runner.follow(List.of(job.id()));
            return job;
        }

        @Override
        public void close() {
            runner.letGo(level, actor);
            actor.discard();
            if (partner != null) {
                partner.letGo(level, peer);
                peer.discard();
            }
            labor.close();
            colony.raze();
        }
    }

    private static void seedChoice(ServerLevel level, int choice) {
        long seed = 0;
        while (true) {
            level.random.setSeed(seed);
            if (Leisure.firstActivity(level) == choice) {
                level.random.setSeed(seed);
                return;
            }
            seed++;
        }
    }

    private static ResidentEntity person(ServerLevel level, BlockPos at) {
        ResidentEntity person = PersonBody.RESIDENT.get().create(level); person.setNoAi(true);
        person.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5); level.addFreshEntity(person); return person;
    }

}
