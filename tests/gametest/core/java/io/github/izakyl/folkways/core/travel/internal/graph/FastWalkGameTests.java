package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.resident.api.Gait;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FastWalkGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FastWalkGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void sweepMeasuresSurface(GameTestHelper helper) {
        var level = helper.getLevel();
        var start = helper.absolutePos(new BlockPos(1, 2, 2));
        var end = start.east(6);
        var body = EntityType.VILLAGER.create(level);
        body.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        body.setOnGround(true);
        for (int x = -1; x <= 7; x++) {
            level.setBlockAndUpdate(start.east(x).below(), Blocks.DIRT.defaultBlockState());
        }
        var region = new PathNavigationRegion(level, start.offset(-8, -8, -8), end.offset(8, 8, 8));
        var dirt = Sweep.from(region, body, new WalkNodeEvaluator(), Set.of(end), end, false);
        for (int x = -1; x <= 7; x++) {
            level.setBlockAndUpdate(start.east(x).below(), Blocks.STONE_BRICKS.defaultBlockState());
        }
        var paved = Sweep.from(region, body, new WalkNodeEvaluator(), Set.of(end), end, false);
        helper.assertTrue(dirt.reached() && paved.reached(), "both surfaces are walkable");
        double ordinary = dirt.nodes().stream().mapToDouble(Sweep::walkedCost).sum();
        double fast = paved.nodes().stream().mapToDouble(Sweep::walkedCost).sum();
        helper.assertTrue(fast < ordinary && Math.abs(ordinary / fast - Gait.multiplier(level, start)) < 0.01,
            "sweep measures shorter travel time on paving");
        body.discard();
        helper.succeed();
    }
}
