package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SiteApproachGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SiteApproachGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void changedCellsCannotHoldTheWorkerOrItsFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos feet = helper.absolutePos(new BlockPos(8, 2, 8));
        level.setBlock(feet.below(), Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(SiteApproach.stands(level, feet, Set.of()), "the intact floor holds a worker");
        for (BlockPos changed : List.of(feet, feet.above(), feet.below())) {
            helper.assertTrue(!SiteApproach.stands(level, feet, Set.of(changed)),
                "a piece must not occupy its worker or remove its floor");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void scaffoldRungsAndTopsAreUsefulFootings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos foot = helper.absolutePos(new BlockPos(8, 2, 8));
        level.setBlock(foot.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(foot, ScaffoldAction.state(), 3);
        level.setBlock(foot.above(), ScaffoldAction.state(), 3);
        BlockPos top = foot.above(2);
        helper.assertTrue(SiteApproach.stands(level, foot, Set.of()), "a worker can climb inside scaffolding");
        helper.assertTrue(SiteApproach.stands(level, top, Set.of()), "a worker can stand on its top");
        BlockPos focus = top.offset(2, 0, 0);
        helper.assertTrue(SiteApproach.stances(level, focus, Set.of(focus), List.of(top)).getFirst().equals(top),
            "a completed scaffold gives a preferred working position near the target");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void stalePlannedFootingsAreReplacedByCurrentGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos focus = helper.absolutePos(new BlockPos(8, 2, 8));
        BlockPos old = focus.west(2);
        BlockPos current = focus.east(2);
        level.setBlock(current.below(), Blocks.STONE.defaultBlockState(), 3);
        List<BlockPos> stances = SiteApproach.stances(level, focus, Set.of(focus), List.of(old));
        helper.assertTrue(!stances.contains(old) && stances.contains(current),
            "the worker finds existing ground instead of trusting the old plan");
        level.setBlock(current.above(), Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(!SiteApproach.stances(level, focus, Set.of(focus), List.of(current)).contains(current),
            "a footing closed in by later work is no longer offered");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aCliffTopOutsideTheSiteDoesNotHideTheGroundUnderTheWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos ground = helper.absolutePos(new BlockPos(8, 2, 8));
        BlockPos focus = ground.above(8);
        BlockPos top = focus.offset(0, 3, -2);
        level.setBlock(ground.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(top.below(), Blocks.STONE.defaultBlockState(), 3);
        BoundingBox site = new BoundingBox(focus).inflatedBy(2);
        helper.assertValueEqual(entries(level, focus, site), Set.of(top, ground),
            "with only the cliff top in reach, the worker may also start from the ground");
        helper.assertValueEqual(entries(level, focus, site.inflatedBy(1)), Set.of(top),
            "a place in reach inside the site is enough");
        level.setBlock(top.below(), Blocks.AIR.defaultBlockState(), 3);
        helper.assertValueEqual(entries(level, focus, site), Set.of(ground), "with nothing in reach the ground is left");
        helper.succeed();
    }

    private static Set<BlockPos> entries(ServerLevel level, BlockPos focus, BoundingBox site) {
        Set<BlockPos> changes = Set.of(focus);
        return Set.copyOf(SiteApproach.entries(level, focus, changes, List.of(), site,
            feet -> SiteApproach.stands(level, feet, changes)));
    }
}
