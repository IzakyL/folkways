package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.plan.internal.PlanningFixture;
import io.github.izakyl.folkways.core.plan.internal.Shown;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.ColonyLabor;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.NodeState;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.PreemptReason;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkExertion;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.internal.BodyRunner;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class LivingPreemptionGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(LivingPreemptionGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void settledEffortFeedsHungerAndLeavesNoFatigueField(GameTestHelper helper) {
        Colony colony = Colonies.mint(helper.getLevel().getServer());
        Body body = PersonBody.RESIDENT.get().create(helper.getLevel());
        var savedBody = body.mob().saveWithoutId(new net.minecraft.nbt.CompoundTag());
        savedBody.put("innate_traits", new net.minecraft.nbt.ListTag());
        body.mob().load(savedBody);
        body.mob().moveTo(helper.absolutePos(new BlockPos(1, 2, 1)).getCenter());
        helper.getLevel().addFreshEntity(body.mob());
        colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow();
        body.joinColony(colony.id());
        try {
            WorkExertion.performed(body.mob(), 2, 1, 3);
            colony.service(LivingContent.ID, LivingPresence.class).orElseThrow()
                .refresh(helper.getLevel().getServer());
            var saved = colony.kept(LivingContent.ID);
            helper.assertTrue(Math.abs(saved.getList("hunger", 10).getCompound(0).getFloat("Exhaustion")
                - 0.19F) < 0.00001F, "food consumes standard work plus distance, independent of labor ticks");
            helper.assertFalse(saved.contains("rest"),
                "fatigue is read from the schedule in force and never written into the living bag");
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void ordinaryNeedsPreemptButStoicNeedsWaitUntilUrgent(GameTestHelper helper) {
        Colony colony = Colonies.mint(helper.getLevel().getServer());
        ServerLevel level = helper.getLevel();
        Body body = PersonBody.RESIDENT.get().create(level);
        UUID resident = body.resident().id();
        WorldPos bed = WorldPos.of(level, helper.absolutePos(BlockPos.ZERO));
        try {
            body.pack().setItem(0, new ItemStack(Items.BREAD));
            InventoryObservations.publish(colony, level, Map.of(resident, body));
            // A world that keeps no day clock is left to the rules it had: patience still decides whether an
            // ordinary need may cut into work.
            clocked(colony, level, false, 6000, () -> {
                for (boolean urgent : List.of(false, true)) {
                    keep(colony, resident, bed, urgent);
                    for (int stoic : List.of(0, 1)) {
                        LivingPresence living = new LivingPresence(colony);
                        List<Urge> offers = living.urges(worker(body, stoic), colony.view(level));
                        Urge urge = offers.stream().filter(offer -> offer.id().equals(LivingPresence.EAT))
                            .findFirst().orElseThrow();
                        helper.assertTrue(urge.preempts() == (stoic == 0 || urgent),
                            "meal preemption policy for stoic=" + stoic + ", urgent=" + urgent);
                        helper.assertTrue(urge.weight() == (urgent ? Urge.NOW : Urge.SPARE),
                            "stoic affects preemption permission, not the weight of the meal");
                        if (stoic == 0) {
                            assertTakeover(helper, colony, body, urge, false);
                        }
                    }
                }
            });
            // With a day clock the schedule decides: in a work slot an ordinary meal waits behind work as a
            // fallback, whatever the resident's patience, and only the survival valves still cut in.
            clocked(colony, level, true, 6000, () -> {
                keep(colony, resident, bed, false);
                for (int stoic : List.of(0, 1)) {
                    LivingPresence living = new LivingPresence(colony);
                    List<Urge> offers = living.urges(worker(body, stoic), colony.view(level));
                    Urge meal = offers.stream().filter(offer -> offer.id().equals(LivingPresence.EAT))
                        .findFirst().orElseThrow();
                    helper.assertFalse(meal.preempts(),
                        "an ordinary meal never cuts into a work slot, stoic=" + stoic);
                    helper.assertValueEqual(meal.priority(), Urge.Priority.IDLE, "the meal waits behind work");
                    helper.assertValueEqual(meal.weight(), Urge.SPARE, "the fallback keeps the meal's weight");
                    helper.assertTrue(offers.stream().noneMatch(offer -> offer.id().equals(LivingPresence.SLEEP)),
                        "a work slot asks for no ordinary sleep");
                    if (stoic == 0) {
                        assertTakeover(helper, colony, body, meal, false);
                    }
                }
                keep(colony, resident, bed, true);
                for (int stoic : List.of(0, 1)) {
                    LivingPresence living = new LivingPresence(colony);
                    List<Urge> offers = living.urges(worker(body, stoic), colony.view(level));
                    Urge meal = offers.stream().filter(offer -> offer.id().equals(LivingPresence.EAT))
                        .findFirst().orElseThrow();
                    helper.assertTrue(meal.preempts(), "critical hunger still cuts in, stoic=" + stoic);
                    helper.assertValueEqual(meal.weight(), Urge.NOW, "critical hunger keeps its weight");
                    helper.assertTrue(offers.stream().noneMatch(offer -> offer.id().equals(LivingPresence.SLEEP)),
                        "a work slot asks for no sleep even when hunger is critical");
                    if (stoic == 0) {
                        assertTakeover(helper, colony, body, meal, false);
                    }
                }
            });
            // In a sleep slot the schedule asks for sleep itself; patience still decides whether it preempts, and
            // the need is never urgent.
            clocked(colony, level, true, 16800, () -> {
                keep(colony, resident, bed, false);
                for (int stoic : List.of(0, 1)) {
                    LivingPresence living = new LivingPresence(colony);
                    List<Urge> offers = living.urges(worker(body, stoic), colony.view(level));
                    Urge sleep = offers.stream().filter(offer -> offer.id().equals(LivingPresence.SLEEP))
                        .findFirst().orElseThrow();
                    helper.assertFalse(sleep.urgent(), "sleep is never urgent, stoic=" + stoic);
                    helper.assertTrue(sleep.preempts() == (stoic == 0), "patience still defers sleep, stoic=" + stoic);
                    helper.assertValueEqual(sleep.weight(), Urge.SPARE, "sleep keeps its spare weight");
                    helper.assertValueEqual(sleep.disposition(), Disposition.END, "sleep ends the holding");
                    if (stoic == 0) {
                        assertTakeover(helper, colony, body, sleep, true);
                    }
                }
            });
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    private static void keep(Colony colony, UUID resident, WorldPos bed, boolean urgent) {
        colony.keep(LivingContent.ID, Writer.of(new LivingPresence(colony).save()).blob("pets",
            Writer.of().longValue("next_attempt", -1L).uuids("pets", List.of()).tag())
            .children("hunger", List.of(resident), id -> Writer.of().uuid("resident", id)
                .integer("FoodLevel", urgent ? 4 : 14).decimal("Saturation", 0).decimal("Exhaustion", 0).tag())
            .children("claims", List.of(resident), id -> Writer.of().uuid("resident", id)
                .blob("bed", bed.save()).tag()).tag());
    }

    /**
     * Runs the body with this colony's day clock answered as asked and the hour moved, both put back before this
     * returns. The world's own rule is never moved: a batch runs side by side, and the answer is one colony's alone.
     */
    private static void clocked(Colony colony, ServerLevel level, boolean cycles, long dayTime, Runnable body) {
        long day = level.getDayTime();
        Boolean was = ScheduleGate.forcedCycles(colony);
        ScheduleGate.forceCycles(colony, cycles);
        level.setDayTime(dayTime);
        try {
            body.run();
        } finally {
            level.setDayTime(day);
            ScheduleGate.forceCycles(colony, was);
        }
    }

    private static void assertTakeover(GameTestHelper helper, Colony colony, Body body, Urge urge,
            boolean sleep) {
        ServerLevel level = helper.getLevel();
        ColonyData data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
        ColonyLabor labor = new ColonyLabor(data, level.dimension());
        BodyRunner runner = new BodyRunner(body.id(), labor.execution());
        Body other = PersonBody.RESIDENT.get().create(level);
        BodyRunner next = new BodyRunner(other.id(), labor.execution());
        List<Ending> releases = new ArrayList<>();
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), LivingContent.ID, WorkSite.at(level, body.mob().blockPosition()),
            Stances.WHEREVER, Workload.Once.of(1000)).done();
        Node work = new Node() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Outcome commit(ServerLevel world, Worker who) {
                return Outcome.done();
            }

            @Override
            public void released(ServerLevel world, Worker who, Ending ending) {
                releases.add(ending);
            }
        };
        try {
            PlanningFixture.apply(labor, level, List.of(), Shown.delta(work));
            runner.follow(List.of(work.id()));
            labor.tick(runner, level, body);
            helper.assertValueEqual(runner.holding().orElseThrow(), work.id(), "the first resident starts colony work");

            boolean hard = urge.urgent();
            Node doing = urge.take().get();
            helper.assertTrue(labor.execution().personal().ready(doing, level), "the real need is ready to start");
            runner.takeover(level, body, urge, doing);
            if (hard) {
                helper.assertTrue(runner.softPreempt().isEmpty(), "an urgent need ends the holding immediately");
            } else {
                var soft = runner.softPreempt().orElseThrow();
                helper.assertValueEqual(soft.reason(), PreemptReason.URGE, "the soft preempt records its cause");
                helper.assertValueEqual(soft.result(), sleep ? Disposition.END : Disposition.SUSPEND,
                    "sleep and food request different dispositions");
                labor.tick(runner, level, body);
            }
            helper.assertValueEqual(runner.ownUrge().orElseThrow(), urge.id(), "the need takes over the runner");
            if (sleep) {
                helper.assertValueEqual(releases, List.of(Ending.DROPPED), "sleep ends the holding exactly once");
                helper.assertValueEqual(labor.state(work.id()).orElseThrow(), NodeState.PENDING,
                    "sleep requeues colony work");
                helper.assertFalse(colony.isHeld(work.id()) || colony.isSuspended(work.id()),
                    "released work has no holding");
                helper.assertTrue(runner.suspendedNodes().isEmpty(), "sleep leaves no entry for resuming this job");
                next.follow(List.of(work.id()));
                labor.tick(next, level, other);
                helper.assertValueEqual(next.holding().orElseThrow(), work.id(), "another resident can take the job");
            } else {
                helper.assertTrue(colony.isSuspended(work.id()), "eating keeps the colony holding suspended");
                helper.assertTrue(releases.isEmpty(), "eating does not end the holding");
                runner.letGo(level, body, "urge-gone");
                runner.resume(level, body);
                helper.assertValueEqual(runner.holding().orElseThrow(), work.id(), "the same resident resumes after food");
            }
        } finally {
            runner.letGo(level, body);
            next.letGo(level, other);
            labor.close();
            other.mob().discard();
        }
    }

    private static Worker worker(Body body, int stoic) {
        return TestWorker.of(body).effects(() -> PerkPool.effects(Map.of(PerkPool.STOIC, stoic)));
    }
}
