package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;

public final class Gait {

    public static final TagKey<Block> FAST_WALK = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("folkways_core", "fast_walk"));

    public static double multiplier(BlockGetter level, BlockPos feet) {
        return level.getBlockState(feet).is(FAST_WALK) || level.getBlockState(feet.below()).is(FAST_WALK)
            ? FolkwaysConfig.fastWalkMultiplier() : 1.0D;
    }

    public static float walkingCost(BlockGetter level, BlockPos from, BlockPos to, float distance) {
        return (float) (distance * (1 / multiplier(level, from) + 1 / multiplier(level, to)) / 2);
    }

    public static final double BLOCKS_PER_TICK = 0.165D;

    private Gait() {
    }

    public static int ticksToWalk(double blocks) {
        return (int) Math.ceil(blocks / BLOCKS_PER_TICK);
    }
}
