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

public final class BombRackBlock extends HorizontalStation implements EntityBlock {
    public BombRackBlock() {
        super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BombRackBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                   BlockEntityType<T> type) {
        return level.isClientSide() ? null : (world, pos, block, entity) -> {
            if (entity instanceof BombRackBlockEntity rack) rack.tick();
        };
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == Direction.UP && level.getBlockEntity(pos) instanceof BombRackBlockEntity rack
            && rack.powering() ? 15 : 0;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && !level.isClientSide()
            && level.getBlockEntity(pos) instanceof BombRackBlockEntity rack) {
            for (int i = 0; i < rack.inventory.getSlots(); i++) {
                popResource(level, pos, rack.inventory.getStackInSlot(i));
            }
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
