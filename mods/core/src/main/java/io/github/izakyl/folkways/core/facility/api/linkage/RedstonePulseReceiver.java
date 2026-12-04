package io.github.izakyl.folkways.core.facility.api.linkage;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** A block that performs one action when redstone power rises from zero. */
public interface RedstonePulseReceiver {
    /** Several cells may carry the same pulse control. */
    default BlockPos pulsePosition(BlockState state, BlockPos cell) {
        return cell;
    }
}
