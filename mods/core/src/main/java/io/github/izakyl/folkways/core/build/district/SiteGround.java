package io.github.izakyl.folkways.core.build.district;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

public final class SiteGround {

    public static final int MAX_SLOPE = 2;
    public static final int MAX_FOUNDATION = 6;
    public static final TagKey<Block> REPLACEABLE = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("folkways_core", "site_replaceable"));
    public static final TagKey<Block> VEGETATION = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("folkways_core", "site_vegetation"));

    private SiteGround() {
    }

    public static boolean foundationFits(ServerLevel level, BlockPos top, Set<BlockPos> claimed,
            boolean shallowWater) {
        return foundationFits(level, top, claimed, shallowWater, REPLACEABLE);
    }

    public static boolean foundationFits(ServerLevel level, BlockPos top, Set<BlockPos> claimed,
            boolean shallowWater, TagKey<Block> replaceable) {
        for (int depth = 0; depth <= MAX_FOUNDATION; depth++) {
            BlockPos pos = top.below(depth);
            if (pos.getY() < level.getMinBuildHeight() || !replaceable(level, pos, shallowWater, replaceable)
                || claimed.contains(pos)) {
                return false;
            }
            if (level.getBlockState(pos).isSolidRender(level, pos)) {
                return true;
            }
        }
        return false;
    }

    /** The surface under any trees or plants, so a forest reads as the ground it stands on. */
    public static int groundY(ServerLevel level, int x, int z) {
        return groundY(level, x, z, VEGETATION);
    }

    public static int groundY(ServerLevel level, int x, int z, TagKey<Block> vegetation) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos(x, y - 1, z);
        while (y > level.getMinBuildHeight() && vegetation(level.getBlockState(below), vegetation)) {
            y--;
            below.move(0, -1, 0);
        }
        // The motion-blocking heightmap can retain the seabed height until a fluid update.
        // Walk through contiguous water explicitly so shallow-water modules start at its surface.
        while (y < level.getMaxBuildHeight() && level.getBlockState(new BlockPos(x, y, z)).is(Blocks.WATER)) {
            y++;
        }
        return y;
    }

    public static boolean vegetation(BlockState state) {
        return vegetation(state, VEGETATION);
    }

    public static boolean vegetation(BlockState state, TagKey<Block> tag) {
        return !state.isAir() && state.is(tag);
    }

    public static boolean replaceable(ServerLevel level, BlockPos pos, boolean shallowWater) {
        return replaceable(level, pos, shallowWater, REPLACEABLE);
    }

    public static boolean replaceable(ServerLevel level, BlockPos pos, boolean shallowWater, TagKey<Block> tag) {
        BlockState state = level.getBlockState(pos);
        if (shallowWater && state.is(Blocks.WATER)) {
            return true;
        }
        return state.getFluidState().isEmpty() && !state.hasBlockEntity()
            && (state.isAir() || state.is(tag));
    }
}
