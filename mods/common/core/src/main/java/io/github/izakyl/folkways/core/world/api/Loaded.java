package io.github.izakyl.folkways.core.world.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class Loaded {

    private Loaded() {
    }

    public static boolean around(LevelReader level, BlockPos cell, int reach) {
        return level.hasChunksAt(cell.getX() - reach, cell.getY(), cell.getZ() - reach,
            cell.getX() + reach, cell.getY(), cell.getZ() + reach);
    }

    /**
     * The block as it stands, or air where nothing is loaded. {@link Level#getBlockState} takes out a chunk ticket for
     * a tick, so whoever polls a cell with it every tick keeps its chunk from ever unloading, isLoaded check or not.
     */
    public static BlockState state(Level level, BlockPos cell) {
        if (!(level instanceof ServerLevel server)) {
            return level.getBlockState(cell);
        }
        var chunk = server.getChunkSource().getChunkNow(cell.getX() >> 4, cell.getZ() >> 4);
        return chunk == null || level.isOutsideBuildHeight(cell) ? Blocks.AIR.defaultBlockState()
            : chunk.getBlockState(cell);
    }
}
