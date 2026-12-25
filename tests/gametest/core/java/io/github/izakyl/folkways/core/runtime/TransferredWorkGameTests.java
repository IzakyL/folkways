package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Work goes back to the plan when its resident leaves for another dimension, and waits for one merely unloaded. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TransferredWorkGameTests {
    private static final ResourceLocation WORK =
        ResourceLocation.fromNamespaceAndPath("folkways_test", "transferred_work");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(TransferredWorkGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void workLeftBehindByADimensionChangeIsTakenByAnother(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Body first = scene.resident(2);
        AtomicReference<Body> second = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(scene.working.contains(first.id()), "the work has begun"))
            .thenExecute(() -> {
                scene.bodies.add(scene.nether.send(first.mob(), 5, 5));
                helper.assertTrue(first.mob().getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                    "the resident left for the Nether");
                second.set(scene.resident(10));
            })
            .thenWaitUntil(() -> helper.assertTrue(
                scene.colony.holder(scene.job.id()).filter(second.get().id()::equals).isPresent(),
                "the abandoned work is assigned again; first=" + first.id()
                    + " holder=" + scene.colony.holder(scene.job.id())
                    + " endings=" + scene.endings))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void workOfAnUnloadedResidentStaysTheirs(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Body first = scene.resident(2);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(scene.working.contains(first.id()), "the work has begun"))
            .thenExecute(() -> {
                first.mob().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                scene.resident(10);
            })
            .thenIdle(250)
            .thenExecute(() -> helper.assertTrue(
                scene.colony.holder(scene.job.id()).filter(first.id()::equals).isPresent(),
                "an ordinary unload keeps the work for the resident's return"))
            .thenSucceed();
    }

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final LaborFixture labour;
        final Elsewhere nether;
        final List<Entity> bodies = new ArrayList<>();
        final List<UUID> working = new ArrayList<>();
        final List<String> endings = new ArrayList<>();
        final Node job;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            labour = new LaborFixture(colony, level);
            nether = new Elsewhere(helper);
            for (BlockPos floor : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
                helper.setBlock(floor, Blocks.STONE);
            }
            NodeSpec spec = NodeSpec.of(UUID.randomUUID(), WORK, new WorkSite.AtBlock(at(6)), Stances.at(at(6)),
                (Workload.Continuous) (where, who) -> {
                    working.add(who.resident().id());
                    return true;
                }).done();
            job = new Node() {
                public NodeSpec spec() {
                    return spec;
                }

                public void released(ServerLevel where, Worker who, Ending how) {
                    endings.add(level.getGameTime() + " released " + how);
                }

                public Outcome commit(ServerLevel where, Worker who) {
                    return Outcome.done();
                }
            };
            colony.submit(WORK, level.dimension(), Grown.of(job), (id, how) -> endings.add(level.getGameTime() + " ended " + how));
            helper.onEachTick(labour::tick);
            Cleanup.on(helper, this::close);
        }

        WorldPos at(int x) {
            return WorldPos.of(level, helper.absolutePos(new BlockPos(x, 1, 2)));
        }

        Body resident(int x) {
            Body body = PersonBody.RESIDENT.get().create(level);
            BlockPos feet = at(x).block(level);
            body.mob().moveTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
            level.addFreshEntity(body.mob());
            colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow();
            body.joinColony(colony.id());
            bodies.add(body.mob());
            return body;
        }

        void close() {
            labour.close();
            bodies.stream().filter(java.util.Objects::nonNull).forEach(Entity::discard);
            colony.raze();
            nether.close();
        }
    }
}
