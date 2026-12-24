package io.github.izakyl.folkways.vanilla.cookery.tools;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.runtime.ShiftScene;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.vanilla.cookery.CookeryContent;
import io.github.izakyl.folkways.vanilla.cookery.CookeryPresence;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The end of a shift finds a cook with a shared knife in its pack. */
@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ToolHandoverGameTests {
    private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "tool_handover_test");
    private static final ItemSpec KNIVES = ItemSpec.of(TagMod.KITCHEN_KNIFE);
    private static final Set<UUID> TIRED = new HashSet<>();
    private static final Set<UUID> RESTING = new HashSet<>();

    @SubscribeEvent
    public static void declare(Declaring event) {
        event.urges(OWNER, (colony, who, view) -> TIRED.contains(who.resident().id())
            ? List.of(new Urge(OWNER, Urge.SPARE, true, () -> rest(who)).withPreemption(Disposition.END)) : List.of());
        Participations.register(PersonBody.ID, Stake.urge(OWNER), Participation.ALWAYS);
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ToolHandoverGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void aBorrowedKnifeGoesBackBeforeItsBorrowerRests(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body body = borrower(helper, scene);
        helper.startSequence()
            .thenWaitUntil(() -> borrowed(helper, scene, body))
            .thenExecute(() -> leave(scene, body))
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(body.id()), "the cook goes to rest" + scene.told()))
            .thenExecute(() -> {
                helper.assertTrue(knives(body) == 0 && Goods.countIn(scene.store, KNIVES) == 1,
                    "with the knife back in store for the next shift" + scene.told());
                helper.assertTrue(tools(scene).pool.leases(scene.colony.id()).isEmpty(), "and the loan settled");
                helper.assertTrue(scene.finished.isEmpty(), "the work itself is not done off duty");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aKnifeWithNowhereToGoDoesNotKeepItsBorrowerUp(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body body = borrower(helper, scene);
        long[] left = {0};
        helper.startSequence()
            .thenWaitUntil(() -> borrowed(helper, scene, body))
            .thenExecute(() -> {
                for (int slot = 0; slot < scene.store.getContainerSize(); slot++) {
                    scene.store.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                }
                left[0] = scene.level.getGameTime();
                leave(scene, body);
            })
            .thenWaitUntil(() -> helper.assertTrue(RESTING.contains(body.id()), "the cook rests all the same" + scene.told()))
            .thenExecute(() -> {
                helper.assertTrue(scene.level.getGameTime() - left[0] < 600, "before long");
                helper.assertValueEqual(knives(body), 1L, "it keeps the knife meanwhile");
                scene.store.setItem(0, ItemStack.EMPTY);
                TIRED.remove(body.id());
            })
            .thenWaitUntil(() -> helper.assertTrue(knives(body) == 0 && Goods.countIn(scene.store, KNIVES) == 1,
                "the knife goes back once there is room" + scene.told()))
            .thenSucceed();
    }

    private static Body borrower(GameTestHelper helper, ShiftScene scene) {
        ResidentEntity resident = PersonBody.RESIDENT.get().create(scene.level);
        Body body = scene.join(resident, PersonContent.ID, 3);
        resident.joinColony(scene.colony.id());
        // The kitchen's shared tools are kept for farms as well.
        Levels.work(scene.colony, body.id(), FarmingContent.VOCATION, true, Keenness.SECOND);
        Levels.work(scene.colony, body.id(), WaresContent.CRAFTING, true, Keenness.SECOND);
        scene.store.setItem(0, new ItemStack(ModItems.IRON_KITCHEN_KNIFE.get()));
        boolean[] asked = {false};
        helper.onEachTick(() -> {
            if (!asked[0] && scene.colony.service(CookeryContent.ID, CookeryPresence.class).isPresent()) {
                asked[0] = true;
                ask(helper, scene);
            }
        });
        return body;
    }

    private static void ask(GameTestHelper helper, ShiftScene scene) {
        BlockPos far = helper.absolutePos(new BlockPos(20, 1, 3));
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, WorkSite.at(scene.level, far), Stances.at(scene.level, far),
            Workload.Once.of(400)).vocation(WaresContent.trade())
            .tools(new ToolUse(new ToolNeed.Tagged(TagMod.KITCHEN_KNIFE), 0)).done();
        Node cut = new Node() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Outcome commit(ServerLevel level, Worker worker) {
                scene.finished.add(worker.resident().id());
                return Outcome.done();
            }
        };
        scene.colony.submit(OWNER, scene.level.dimension(), tools(scene).decorate(Grown.of(cut)), (id, how) -> { });
    }

    private static void borrowed(GameTestHelper helper, ShiftScene scene, Body body) {
        helper.assertTrue(knives(body) == 1, "the cook borrows the knife" + scene.told());
    }

    private static void leave(ShiftScene scene, Body body) {
        TIRED.add(body.id());
        scene.offDuty(body);
    }

    private static TaskTools tools(ShiftScene scene) {
        return scene.colony.service(CookeryContent.ID, CookeryPresence.class).orElseThrow().tools();
    }

    private static long knives(Body body) {
        return Goods.countIn(body.pack(), KNIVES);
    }

    private static Node rest(Worker who) {
        UUID id = who.resident().id();
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER,
            WorkSite.at((ServerLevel) who.body().level(), who.body().blockPosition()), Stances.WHEREVER,
            (Workload.Continuous) (level, worker) -> RESTING.add(id) || TIRED.contains(id)).done();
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
    }
}
