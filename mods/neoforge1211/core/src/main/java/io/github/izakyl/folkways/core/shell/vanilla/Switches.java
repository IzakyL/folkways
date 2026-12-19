package io.github.izakyl.folkways.core.shell.vanilla;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;

final class Switches {
    private Switches() {
    }

    static void pull(BlockState state, ServerLevel level, BlockPos pos) {
        ((LeverBlock) state.getBlock()).pull(state, level, pos, null);
    }

    static void press(BlockState state, ServerLevel level, BlockPos pos) {
        ((ButtonBlock) state.getBlock()).press(state, level, pos, null);
    }
}
