package io.github.izakyl.folkways.core.work.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

final class SchematicBlocks {
    private SchematicBlocks() {
    }

    static boolean plant(ServerLevel level, BlockPos pos, BlockState state, ItemStack stack) {
        var block = state.getBlock();
        if (!(block instanceof BushBlock || block instanceof GrowingPlantBlock
            || block instanceof SugarCaneBlock || block instanceof CactusBlock)) {
            return false;
        }
        // A refused plant must not fall through to unconditional schematic placement.
        if (state.canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, state);
        }
        return true;
    }

    // Reproduce Level.setBlock's notification path for a direct section write.
    // Updating the adjacent rail shapes here would change the printed track.
    static void notifyRail(ServerLevel level, BlockPos pos, LevelChunk chunk, BlockState old, BlockState state, int flags) {
        if (level.getBlockState(pos) != state) {
            return;
        }
        if (old != state) {
            level.setBlocksDirty(pos, old, state);
        }
        FullChunkStatus status = chunk.getFullStatus();
        if (status != null && status.isOrAfter(FullChunkStatus.BLOCK_TICKING)) {
            level.sendBlockUpdated(pos, old, state, flags);
        }
        level.onBlockStateChange(pos, old, state);
    }
}
