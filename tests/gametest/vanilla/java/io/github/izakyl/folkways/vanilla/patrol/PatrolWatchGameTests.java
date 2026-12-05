package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class PatrolWatchGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PatrolWatchGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unchangedRouteFindsNewFooting(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos mark = helper.absolutePos(new BlockPos(2, 10, 2));
        for (int y = -4; y <= 5; y++) {
            level.setBlock(mark.above(y), Blocks.AIR.defaultBlockState(), 2);
        }
        try (var cache = new GeometryCache<WorldPos, Optional<BlockPos>>()) {
            var active = new HashSet<WorldPos>();
            helper.assertTrue(Beats.along(level, List.of(mark), cache, active).isEmpty(),
                "route has no standable stops");
            level.setBlock(mark, Blocks.STONE.defaultBlockState(), 2);
            helper.assertValueEqual(Beats.along(level, List.of(mark), cache, active).getFirst().at(),
                WorldPos.of(level, mark.above()), "new floor admits a stop without editing the route");
            level.setBlock(mark, Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(Beats.along(level, List.of(mark), cache, active).isEmpty(),
                "removing the floor invalidates the positive result");
        }
        helper.succeed();
    }
}
