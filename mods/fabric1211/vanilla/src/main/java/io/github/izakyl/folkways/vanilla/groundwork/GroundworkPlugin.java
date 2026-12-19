package io.github.izakyl.folkways.vanilla.groundwork;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class GroundworkPlugin {
    private GroundworkPlugin() {
    }

    static BlockState grass() {
        return Blocks.SHORT_GRASS.defaultBlockState();
    }
}
