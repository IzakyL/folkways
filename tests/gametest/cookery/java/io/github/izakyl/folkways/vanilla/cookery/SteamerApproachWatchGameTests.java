package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.SteamerBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.cookery.KitchenPrefab.Appliance;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SteamerApproachWatchGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SteamerApproachWatchGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void tallSteamerReshapesItsApproachWatch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(4, 1, 4));
        WorldPos at = WorldPos.of(level, base);
        BlockState steamer = ModBlocks.STEAMER.get().defaultBlockState()
            .setValue(SteamerBlock.HALF, false).setValue(SteamerBlock.HAS_LID, false);
        level.setBlockAndUpdate(base.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(base, steamer);
        Appliance actual = KitchenStations.find(level.getBlockState(base)).orElseThrow();
        int[] reads = {0};
        Appliance counted = new Appliance() {
            public boolean matches(BlockState state) {
                return actual.matches(state);
            }

            public BoundingBox approachBounds(ServerLevel world, WorldPos position) {
                return actual.approachBounds(world, position);
            }

            public Optional<Stances> stances(ServerLevel world, WorldPos position) {
                reads[0]++;
                return Optional.empty();
            }
        };
        BlockPos high = base.above(9).east(2);
        try (StationApproach approach = new StationApproach(level, at, counted)) {
            approach.get();
            level.setBlockAndUpdate(high, Blocks.STONE.defaultBlockState());
            approach.get();
            helper.assertValueEqual(reads[0], 1, "the short stack ignores unrelated high writes");
            for (int y = 1; y <= 8; y++) {
                level.setBlockAndUpdate(base.above(y), steamer);
            }
            helper.assertTrue(actual.approachBounds(level, at).maxY() >= high.getY(), "the actual stack grows");
            approach.get();
            helper.assertValueEqual(reads[0], 2, "growing the native stack reshapes the watch");
            level.removeBlock(high, false);
            approach.get();
            helper.assertValueEqual(reads[0], 3, "the expanded watch observes high geometry");
            for (int y = 8; y >= 1; y--) {
                level.removeBlock(base.above(y), false);
            }
            approach.get();
            helper.assertValueEqual(reads[0], 4, "shrinking the stack reshapes the watch");
            level.setBlockAndUpdate(high, Blocks.STONE.defaultBlockState());
            approach.get();
            helper.assertValueEqual(reads[0], 4, "the removed coverage no longer invalidates the approach");
            level.removeBlock(high, false);
        }
        helper.succeed();
    }
}
