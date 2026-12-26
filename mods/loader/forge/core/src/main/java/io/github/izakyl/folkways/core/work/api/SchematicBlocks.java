package io.github.izakyl.folkways.core.work.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.IPlantable;

final class SchematicBlocks {
    private SchematicBlocks() {
    }

    static boolean plant(ServerLevel level, BlockPos pos, BlockState state, ItemStack stack) {
        if (!(state.getBlock() instanceof IPlantable plantable)) {
            return false;
        }
        BlockState plant = plantable.getPlant(level, pos);
        if (plant.is(state.getBlock())) {
            plant = state;
        }
        if (plant.canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, plant);
        }
        return true;
    }

    static void notifyRail(ServerLevel level, BlockPos pos, LevelChunk chunk, BlockState old, BlockState state, int flags) {
        level.markAndNotifyBlock(pos, chunk, old, state, flags, 512);
    }
}
