package io.github.izakyl.folkways.core.work.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.SpecialPlantable;

final class SchematicBlocks {
    private SchematicBlocks() {
    }

    /** True when a plant owns placement, even if it refuses this location. */
    static boolean plant(ServerLevel level, BlockPos pos, BlockState state, ItemStack stack) {
        if (!(state.getBlock() instanceof SpecialPlantable plantable)) {
            return false;
        }
        if (plantable.canPlacePlantAtPosition(stack, level, pos, null)) {
            plantable.spawnPlantAtPosition(stack, level, pos, null);
        }
        return true;
    }

    static void notifyRail(ServerLevel level, BlockPos pos, LevelChunk chunk, BlockState old, BlockState state, int flags) {
        level.markAndNotifyBlock(pos, chunk, old, state, flags, 512);
    }
}
