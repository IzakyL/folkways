package io.github.izakyl.folkways.core.runtime;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.RunBoundary;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeKinds;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ReservationPool;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What becomes of work and goods in hand when a resident's working hours end. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OffDutyGameTests {
    private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("folkways_core", "off_duty_test");
    private static final ResourceLocation DECLARED = ResourceLocation.fromNamespaceAndPath("folkways_core", "off_duty_declared");
    // Who did the work a script declared, by where it is.
    private static final Map<WorldPos, List<UUID>> DONE = new HashMap<>();
    private static final Map<UUID, List<Urge>> FELT = new HashMap<>();
    // Those about a need of their own right now.
    private static final Set<UUID> RESTING = new HashSet<>();

    @SubscribeEvent
    public static void declare(Declaring event) {
        event.urges(OWNER, (colony, who, view) -> FELT.getOrDefault(who.resident().id(), List.of()));
        Participations.register(PersonBody.ID, Stake.urge(OWNER), Participation.ALWAYS);
        event.nodeKind(new NodeKinds.Kind(DECLARED, true, (level, id, at, parameters) -> new Node() {
            @Override
            public NodeSpec spec() {
                return NodeSpec.of(id, DECLARED, new WorkSite.AtBlock(at), Stances.at(at.at(at.cell().above())),
                    Workload.Once.of(1)).needs(new Need(ItemSpec.of(Items.OAK_PLANKS), ShiftScene.LOAD, true),
                    new Need(ItemSpec.of(Items.COBBLESTONE), ShiftScene.LOAD, true)).done();
            }

            @Override
            public Outcome commit(ServerLevel world, Worker worker) {
                DONE.computeIfAbsent(at, unused -> new ArrayList<>()).add(worker.resident().id());
                return Outcome.done();
            }
        }, (level, at, parameters) -> !DONE.containsKey(at)));
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(OffDutyGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void materialsGoBackBeforeRestAndTheNextShiftFinishesTheWork(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> carries(helper, scene, first, ShiftScene.LOAD))
            .thenExecute(() -> {
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> {
                helper.assertFalse(RESTING.contains(first.id()) && planks(first) > 0,
                    "rest waits until the materials are back");
                helper.assertTrue(RESTING.contains(first.id()), "the resident goes to rest" + scene.told());
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the next shift takes the same planks out again" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(planks(first) + planks(second) + scene.stored(Items.OAK_PLANKS), 0,
                    "nothing is left over or copied");
                FELT.remove(first.id());
                scene.onDuty(first);
                scene.offDuty(second);
                scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
                scene.ask();
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id(), first.id()),
                "back on duty the resident takes work again" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void aResidentKeepsItsOwnToolsAndRations(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body body = resident(scene, 3);
        Levels.work(scene.colony, body.id(), ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "forestry"),
            true, Keenness.SECOND);
        body.pack().insert(new ItemStack(Items.IRON_AXE));
        body.pack().insert(new ItemStack(Items.BREAD, 2));
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> carries(helper, scene, body, ShiftScene.LOAD))
            .thenExecute(() -> {
                scene.offDuty(body);
                // Giving up the trade that let it haul does not leave the resident with the goods.
                Levels.work(scene.colony, body.id(), Vocations.HAULING, false, Keenness.SECOND);
            })
            .thenWaitUntil(() -> helper.assertTrue(planks(body) == 0
                && scene.stored(Items.OAK_PLANKS) == ShiftScene.LOAD, "the planks go back" + scene.told()))
            .thenIdle(60)
            .thenExecute(() -> {
                helper.assertValueEqual(body.pack().count(Items.IRON_AXE), 1, "the axe is the resident's own");
                helper.assertValueEqual(body.pack().count(Items.BREAD), 2, "so are its rations");
                helper.assertTrue(scene.finished.isEmpty(), "nobody works off duty");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void emptyHandsGoStraightToRest(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body body = resident(scene, 3);
        scene.offDuty(body);
        scene.ask();
        rest(scene, body, Urge.SPARE);
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> helper.assertTrue(RESTING.contains(body.id()), "there is nothing to wait for"))
            .thenIdle(60)
            .thenExecute(() -> helper.assertTrue(planks(body) == 0 && scene.finished.isEmpty(),
                "no work is taken up"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aFullStoreHoldsUpNeitherTheResidentNorTheWork(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> carries(helper, scene, first, ShiftScene.LOAD))
            .thenExecute(() -> {
                for (int slot = 0; slot < scene.store.getContainerSize(); slot++) {
                    scene.store.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                }
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(first.id()),
                "with nowhere to put the goods the resident rests all the same" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(planks(first), ShiftScene.LOAD, "it keeps the goods meanwhile");
                scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the work was let go for others" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(planks(first), ShiftScene.LOAD, "the goods stay where they were");
                FELT.remove(first.id());
            })
            .thenWaitUntil(() -> helper.assertTrue(planks(first) == 0
                && scene.stored(Items.OAK_PLANKS) == ShiftScene.LOAD, "they go back once there is room" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void aPressingNeedComesBeforePuttingGoodsAway(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> carries(helper, scene, first, ShiftScene.LOAD))
            .thenExecute(() -> {
                rest(scene, first, Urge.NOW);
                scene.offDuty(first);
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(first.id()), "a pressing need is answered"))
            .thenExecute(() -> {
                helper.assertValueEqual(planks(first), ShiftScene.LOAD, "before the goods are put away");
                scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the work does not wait for it" + scene.told()))
            .thenExecute(() -> FELT.remove(first.id()))
            .thenWaitUntil(() -> helper.assertTrue(planks(first) == 0
                && scene.stored(Items.OAK_PLANKS) == ShiftScene.LOAD, "the goods go back afterwards" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void aControlledResidentKeepsItsGoodsButNotTheWork(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> carries(helper, scene, first, ShiftScene.LOAD))
            .thenExecute(() -> {
                FELT.put(first.id(), List.of(Urge.reserve(OWNER)));
                scene.offDuty(first);
                scene.onDuty(second);
                scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the work goes to someone else" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(planks(first), ShiftScene.LOAD, "the player's resident is not sent back");
                FELT.remove(first.id());
            })
            .thenWaitUntil(() -> helper.assertTrue(planks(first) == 0
                && scene.stored(Items.OAK_PLANKS) == ShiftScene.LOAD, "let go, it puts them away" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void materialsFetchedForALaterStepGoBackAndTheNextShiftDoesTheWholeChain(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.bench();
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask(Items.STICK);
        helper.startSequence()
            .thenWaitUntil(() -> carries(helper, scene, first, ShiftScene.LOAD))
            .thenExecute(() -> {
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
            })
            .thenWaitUntil(() -> {
                helper.assertFalse(RESTING.contains(first.id()) && planks(first) > 0, "rest waits for the materials");
                helper.assertTrue(RESTING.contains(first.id()), "the resident goes to rest" + scene.told());
            })
            .thenExecute(() -> {
                helper.assertValueEqual(scene.stored(Items.OAK_PLANKS), ShiftScene.LOAD, "the materials are back");
                helper.assertTrue(scene.made.isEmpty(), "the step they were for is not begun off duty");
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the next shift does the work from the start" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(scene.made, List.of(second.id()), "the goods are made once");
                helper.assertValueEqual(all(scene, Items.OAK_PLANKS, first, second)
                    + all(scene, Items.STICK, first, second), 0, "nothing is left over or copied");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void halfTheMaterialsGoBackAndTheRestAreNotFetched(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        var far = scene.store(16);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        far.setItem(0, new ItemStack(Items.COBBLESTONE, ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask(Items.OAK_PLANKS, Items.COBBLESTONE);
        boolean[] left = {false};
        helper.onEachTick(() -> helper.assertFalse(left[0] && first.pack().count(Items.OAK_PLANKS) > 0
            && first.pack().count(Items.COBBLESTONE) > 0, "nothing more is fetched off duty"));
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(first.pack().count(Items.OAK_PLANKS)
                + first.pack().count(Items.COBBLESTONE) == ShiftScene.LOAD, "one of two materials is fetched" + scene.told()))
            .thenExecute(() -> {
                left[0] = true;
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(first.id()), "the resident goes to rest" + scene.told()))
            .thenExecute(() -> {
                helper.assertTrue(first.pack().count(Items.OAK_PLANKS) + first.pack().count(Items.COBBLESTONE) == 0,
                    "with nothing of the colony's left on it");
                helper.assertValueEqual(scene.stored(Items.OAK_PLANKS) + far.countItem(Items.OAK_PLANKS), ShiftScene.LOAD,
                    "the planks are in store");
                helper.assertValueEqual(scene.stored(Items.COBBLESTONE) + far.countItem(Items.COBBLESTONE),
                    ShiftScene.LOAD, "so is the cobblestone");
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the next shift brings both" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void workAScriptDeclaredIsDoneWheneverItIsWanted(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        var far = scene.store(16);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, 2 * ShiftScene.LOAD));
        far.setItem(0, new ItemStack(Items.COBBLESTONE, 2 * ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        BlockPos cell = helper.absolutePos(new BlockPos(20, 0, 3));
        WorldPos at = WorldPos.of(scene.level, cell);
        JsonObject value = new JsonObject();
        value.addProperty("kind", DECLARED.toString());
        value.addProperty("dimension", scene.level.dimension().location().toString());
        JsonArray where = new JsonArray();
        Stream.of(cell.getX(), cell.getY(), cell.getZ()).forEach(where::add);
        value.add("at", where);
        var context = new StateContext(scene.colony, new Actor.Building(UUID.randomUUID()), Scope.COLONY);
        var operation = StateRegistry.STATES.operation(context, "nodes/errand", value);
        StateRegistry.STATES.operations().prepare(context, operation.name(), operation.arguments()).apply().get().join();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(first.pack().count(Items.OAK_PLANKS)
                + first.pack().count(Items.COBBLESTONE) == ShiftScene.LOAD, "one of two materials is fetched" + scene.told()))
            .thenExecute(() -> {
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(first.id()), "the resident goes to rest" + scene.told()))
            .thenExecute(() -> scene.onDuty(second))
            .thenWaitUntil(() -> helper.assertValueEqual(DONE.getOrDefault(at, List.of()), List.of(second.id()),
                "the next shift does it" + scene.told()))
            .thenExecuteAfter(100, () -> helper.assertValueEqual(DONE.remove(at), List.of(second.id()),
                "it is not asked again while nothing wants it"))
            .thenWaitUntil(() -> helper.assertValueEqual(DONE.getOrDefault(at, List.of()), List.of(second.id()),
                "wanted once more, it is done once more" + scene.told()))
            .thenExecute(() -> DONE.remove(at))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void goodsMadeForALaterStepGoIntoStoreAndTheWorkGoesOnFromThere(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.bench();
        // More planks than one batch takes: made again, the sticks would be too many.
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, 2 * ShiftScene.LOAD));
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        scene.ask(Items.STICK);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(first.pack().count(Items.STICK) == ShiftScene.LOAD,
                "the goods are made" + scene.told()))
            .thenExecute(() -> {
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(first.id()), "the resident goes to rest" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(scene.stored(Items.STICK), ShiftScene.LOAD, "the goods are in store");
                helper.assertTrue(scene.finished.isEmpty(), "and not taken on to where they were going");
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the next shift takes them on" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(scene.made, List.of(first.id()), "without making them again");
                helper.assertValueEqual(all(scene, Items.STICK, first, second), 0, "no sticks are left over");
                helper.assertValueEqual(all(scene, Items.OAK_PLANKS, first, second), ShiftScene.LOAD,
                    "and no further planks are used");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void goodsAlreadyCarriedAndSpokenForAreFreedToo(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body first = resident(scene, 3);
        Body second = resident(scene, 1);
        scene.offDuty(second);
        first.pack().insert(new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        scene.ask();
        // Measured from the scene, since the resident off duty strolls about.
        double pastStore = helper.absolutePos(new BlockPos(9, 1, 2)).getX();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(first.mob().getX() > pastStore,
                "the resident takes what it carries past the store to the work" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(planks(first), ShiftScene.LOAD, "from its pack");
                rest(scene, first, Urge.SPARE);
                scene.offDuty(first);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(first.id()), "the resident goes to rest" + scene.told()))
            .thenExecute(() -> {
                helper.assertValueEqual(scene.stored(Items.OAK_PLANKS), ShiftScene.LOAD, "the planks are in store");
                scene.onDuty(second);
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(second.id()),
                "the next shift finishes the work" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aRunsOutputInThePackIsStillStowedAndTheRunGoesOn(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body body = resident(scene, 3);
        ReservationPool pool = ReservationPool.stowing();
        boolean[] over = {false};
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, WorkSite.at(scene.level, body.mob().blockPosition()),
            Stances.WHEREVER, Workload.Once.of(0)).done();
        scene.colony.submit(OWNER, scene.level.dimension(), Grown.of(new RunBoundary() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public ReservationPool reservations() {
                return pool;
            }

            @Override
            public Optional<Ending> advance(ServerLevel level) {
                return over[0] && !pool.hasCarried() ? Optional.of(Ending.DONE) : Optional.empty();
            }

            @Override
            public void paused() {
            }
        }), (id, how) -> {
            if (how.equals(Ending.DONE)) {
                scene.finished.add(id);
            }
        });
        helper.startSequence()
            .thenIdle(20)
            // Stowing is under way as the shift ends.
            .thenExecute(() -> output(body, pool))
            .thenIdle(3)
            .thenExecute(() -> {
                helper.assertTrue(pool.hasCarried(), "the output is still in the pack");
                rest(scene, body, Urge.SPARE);
                scene.offDuty(body);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(body.id()), "the resident goes to rest" + scene.told()))
            .thenExecute(() -> {
                helper.assertTrue(!pool.hasCarried() && scene.stored(Items.OAK_PLANKS) == ShiftScene.LOAD,
                    "the run has its output in store" + scene.told());
                FELT.remove(body.id());
                RESTING.remove(body.id());
            })
            .thenIdle(20)
            // Off duty already when the run hands it over.
            .thenExecute(() -> output(body, pool))
            .thenWaitUntil(() -> helper.assertTrue(!pool.hasCarried() && planks(body) == 0
                && scene.stored(Items.OAK_PLANKS) == 2 * ShiftScene.LOAD, "nothing stays in the pack" + scene.told()))
            .thenExecute(() -> over[0] = true)
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(spec.id()), "the run comes to its end"))
            .thenSucceed();
    }

    private static void output(Body body, ReservationPool pool) {
        ItemStack goods = new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD);
        body.pack().insert(goods.copy());
        pool.carried(body.id(), goods);
    }

    private static int all(ShiftScene scene, Item item, Body... bodies) {
        return scene.stored(item) + Stream.of(bodies).mapToInt(body -> body.pack().count(item)).sum();
    }

    private static Body resident(ShiftScene scene, int x) {
        ResidentEntity body = PersonBody.RESIDENT.get().create(scene.level);
        Body joined = scene.join(body, PersonContent.ID, x);
        body.joinColony(scene.colony.id());
        return joined;
    }

    private static void carries(GameTestHelper helper, ShiftScene scene, Body body, int count) {
        helper.assertTrue(planks(body) == count, "the first shift takes the planks" + scene.told());
    }

    private static int planks(Body body) {
        return body.pack().count(Items.OAK_PLANKS);
    }

    // A need that lasts until it is no longer felt.
    private static void rest(ShiftScene scene, Body body, double weight) {
        UUID who = body.id();
        FELT.put(who, List.of(new Urge(OWNER, weight, true, () -> {
            NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER,
                WorkSite.at(scene.level, body.mob().blockPosition()), Stances.WHEREVER,
                (Workload.Continuous) (level, worker) -> RESTING.add(who) || FELT.containsKey(who)).done();
            return new Node() {
                @Override
                public NodeSpec spec() {
                    return spec;
                }

                @Override
                public Outcome commit(ServerLevel level, Worker worker) {
                    return Outcome.done();
                }
            };
        }).withPreemption(Disposition.END)));
    }
}
