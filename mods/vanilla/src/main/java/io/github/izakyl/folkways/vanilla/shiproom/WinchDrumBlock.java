package io.github.izakyl.folkways.vanilla.shiproom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public final class WinchDrumBlock extends HorizontalStation implements EntityBlock {
    public WinchDrumBlock() {
        super(Properties.ofFullCopy(Blocks.COPPER_BLOCK));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WinchBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                   BlockEntityType<T> type) {
        return level.isClientSide() ? null : (world, pos, block, entity) -> {
            if (entity instanceof WinchBlockEntity drum) drum.tick();
        };
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    // Weak power straight ahead stops the clutch. Strong power through the copper block to the left reverses drive.
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (direction == state.getValue(FACING).getOpposite()) {
            return level.getBlockEntity(pos) instanceof WinchBlockEntity drum && drum.moving() ? 0 : 15;
        }
        return getDirectSignal(state, level, pos, direction);
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING).getClockWise()
            && level.getBlockEntity(pos) instanceof WinchBlockEntity drum && drum.reversed() ? 15 : 0;
    }
}
