package io.github.izakyl.folkways.vanilla.person.walk;

import io.github.izakyl.folkways.core.resident.api.Going;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.work.support.walk.OnFoot;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ScaffoldWalkGameTests {
    private static final RefusalKind LOST = () -> "folkways.refusal.labor.no_way_there";
    private static final int HEIGHT = 4;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) { event.register(ScaffoldWalkGameTests.class); }

    // One body at a time, from the foot, the rungs and the top of a scaffold against a wall to the floor around it.
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 12000)
    public static void residentsWalkOutOfAScaffoldBesideAWall(GameTestHelper helper) {
        BlockPos foot = scaffold(helper);
        List<Walk> walks = new ArrayList<>();
        for (BlockPos goal : List.of(foot.offset(-6, 0, 0), foot.offset(6, 0, 0), foot.offset(0, 0, 4))) {
            for (double height : new double[] {0, 0.5, 0.9997, 1, 2, HEIGHT}) {
                for (double aside : new double[] {-0.19, 0, 0.19}) {
                    walks.add(new Walk(Vec3.atBottomCenterOf(foot).add(aside, height, aside), goal));
                }
            }
        }
        walk(helper, walks);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void residentsClimbAScaffoldOntoTheLedgeBesideIt(GameTestHelper helper) {
        BlockPos foot = scaffold(helper);
        BlockPos ledge = foot.offset(1, HEIGHT, 0);
        helper.getLevel().setBlockAndUpdate(ledge.below(), Blocks.STONE.defaultBlockState());
        walk(helper, List.of(new Walk(Vec3.atBottomCenterOf(foot), ledge),
            new Walk(Vec3.atBottomCenterOf(foot.offset(-4, 0, 2)), ledge),
            new Walk(Vec3.atBottomCenterOf(ledge), foot.offset(-4, 0, 2))));
    }

    private static BlockPos scaffold(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos foot = helper.absolutePos(new BlockPos(8, 2, 3));
        for (BlockPos at : BlockPos.betweenClosed(foot.offset(-7, -1, -1), foot.offset(7, HEIGHT + 2, 5))) {
            boolean solid = at.getY() < foot.getY() || at.getZ() < foot.getZ();
            level.setBlockAndUpdate(at, solid ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (int y = 0; y < HEIGHT; y++) {
            level.setBlockAndUpdate(foot.above(y),
                Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, 0));
        }
        return foot;
    }

    private record Walk(Vec3 from, BlockPos goal) {
    }

    // No work area is closed here, so nothing relocates a body its own walk does not bring there.
    private static void walk(GameTestHelper helper, List<Walk> walks) {
        ServerLevel level = helper.getLevel();
        Iterator<Walk> left = walks.iterator();
        Walk[] now = {null};
        ResidentEntity[] body = {null};
        OnFoot[] movement = {null};
        Cleanup.on(helper, () -> {
            if (body[0] != null) {
                body[0].discard();
            }
        });
        helper.onEachTick(() -> {
            if (now[0] != null) {
                Going going = movement[0].step(level, body[0], Set.of(WorldPos.of(level, now[0].goal())));
                helper.assertFalse(going instanceof Going.Failed, "the walk is finished: " + now[0] + ", now at "
                    + body[0].position());
                if (!(going instanceof Going.Arrived)) {
                    return;
                }
                movement[0].release(level, body[0]);
                body[0].discard();
                now[0] = null;
            }
            if (left.hasNext()) {
                now[0] = left.next();
                body[0] = PersonBody.RESIDENT.get().create(level);
                body[0].moveTo(now[0].from());
                Walking.INSTANCE.fit(body[0]);
                level.addFreshEntity(body[0]);
                movement[0] = new OnFoot(1, LOST);
                movement[0].setOut(level, body[0], Set.of(WorldPos.of(level, now[0].goal())));
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(now[0] == null && !left.hasNext(), "every walk arrives"));
    }
}
