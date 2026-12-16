package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class LineKeepoutGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(LineKeepoutGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void changingKeepoutResolvesCachedLineWithoutABlockWrite(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos end = start.east(6);
        level.setBlockAndUpdate(start.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(end.below(), Blocks.STONE.defaultBlockState());
        var colony = Colonies.mint(level.getServer());
        try (Line.Geometry geometry = new Line.Geometry(level)) {
            var path = ColonyFront.of(colony).addPath(level, CartsPlugin.LINE, List.of(start, end),
                ColonySettings.empty().with(CartsPlugin.CART.key(), new ColonySettings.Value.Choice(Line.Kind.HAND.entity()))
                    .with(CartsPlugin.ROUND.key(), new ColonySettings.Value.Choice(CartsPlugin.OPEN))).orElseThrow();
            Line first = geometry.get(path).orElseThrow();
            helper.assertTrue(geometry.get(path).orElseThrow() == first, "unchanged geometry reuses the line");
            Runnable remove = Keepouts.install(level, new Object(), (world, x, y, z) ->
                x == end.getX() && z == end.getZ());
            try {
                helper.assertTrue(geometry.get(path).isEmpty(), "live keepout hides the station without a write");
            } finally {
                remove.run();
            }
            helper.assertTrue(geometry.get(path).orElseThrow().station(1).isPresent(),
                "removing the keepout restores the cached geometry without a write");
            for (int y = -4; y <= 5; y++) {
                level.setBlockAndUpdate(end.above(y), Blocks.AIR.defaultBlockState());
            }
            helper.assertTrue(geometry.get(path).isEmpty(), "physical support disappears");
            level.setBlockAndUpdate(end.below(), Blocks.STONE.defaultBlockState());
            helper.assertTrue(geometry.get(path).orElseThrow().station(1).isPresent(), "physical support is watched");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
