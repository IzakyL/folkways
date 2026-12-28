package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Fields;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ComfortFieldsGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ComfortFieldsGameTests.class);
    }

    // Every reader in the level shares one tick's scan budget, and a single reading here takes nearly all of it.
    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "comfort_fields")
    public static void blockComfort(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 12, 2));
        helper.assertValueEqual(Fields.all(), List.of(Fields.SAFETY, Fields.COMFORT), "only two fields");
        level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
        var blocks = List.of(Blocks.COMPOSTER, Blocks.COBWEB, Blocks.GLASS, Blocks.RED_CARPET, Blocks.BOOKSHELF);
        var strengths = List.of(-2.0, -1.0, 2.0, 3.0, 4.0);
        level.setBlockAndUpdate(at, blocks.getFirst().defaultBlockState());
        helper.runAfterDelay(5, () -> {
            for (int i = 0; i < blocks.size(); i++) {
                level.setBlockAndUpdate(at, blocks.get(i).defaultBlockState());
                BlockWatch.flush(level.getServer());
                near(helper, Fields.value(level, Fields.COMFORT, at), strengths.get(i), "strength of " + blocks.get(i));
                near(helper, Fields.value(level, Fields.COMFORT, at.east(4)), strengths.get(i) / 2, "radius 8");
            }
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(at.below(), Blocks.AIR.defaultBlockState());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1250)
    public static void completedWorkMakesFadingNoise(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at;
        try (var h = new HoldingGameTests.Harness(helper)) {
            at = h.at;
            level.setBlockAndUpdate(at, Blocks.CRAFTING_TABLE.defaultBlockState());
            near(helper, Fields.value(level, Fields.COMFORT, at), 0, "idle workstation");
            AtomicInteger commits = new AtomicInteger();
            for (int i = 0; i < 2; i++) {
                var node = h.node(Workload.Once.of(0), commits, false);
                h.start(node);
                h.labor.tick(h.runner, h.level, h.body);
                h.assertEmpty(node);
            }
            helper.assertValueEqual(commits.get(), 2, "two successful work steps");
            near(helper, Fields.value(level, Fields.COMFORT, at), -2, "noise deduplicated at its block");
            near(helper, Fields.value(level, Fields.COMFORT, at.east(3)), -1, "noise radius 6");
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        }
        helper.runAfterDelay(600, () -> near(helper, Fields.value(level, Fields.COMFORT, at), -1, "half faded"));
        helper.runAfterDelay(1201, () -> {
            near(helper, Fields.value(level, Fields.COMFORT, at), 0, "noise expires");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void measuredDarknessLowersSafety(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 12, 2));
        for (BlockPos block : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
            level.setBlockAndUpdate(block, block.equals(at) || block.equals(at.above())
                ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState());
        }
        long now = level.getGameTime();
        Fields.event(level, at, new Fields.Source(Fields.SAFETY, at, 4, 8, now, now + 100, false));
        helper.runAfterDelay(10, () -> {
            helper.assertValueEqual(level.getBrightness(LightLayer.BLOCK, at), 0, "no block light");
            near(helper, Fields.value(level, Fields.SAFETY, at), 2, "darkness lowers existing safety");
            level.setBlockAndUpdate(at, Blocks.TORCH.defaultBlockState());
            helper.runAfterDelay(10, () -> {
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, at) > 0, "torch propagated");
                near(helper, Fields.value(level, Fields.SAFETY, at), 4, "torch restores safety");
                for (BlockPos block : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
                    level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
                }
                helper.succeed();
            });
        });
    }

    private static void near(GameTestHelper helper, double actual, double expected, String message) {
        helper.assertTrue(Math.abs(actual - expected) < 0.02, message + ": " + actual + " != " + expected);
    }
}
