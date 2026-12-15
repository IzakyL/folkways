package io.github.izakyl.folkways.vanilla.shiproom;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public final class GunDirectorBlock extends HorizontalStation implements EntityBlock {
    public GunDirectorBlock() {
        super(Properties.ofFullCopy(Blocks.COPPER_BLOCK));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GunDirectorBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                   BlockEntityType<T> type) {
        return level.isClientSide() ? null : (world, pos, block, entity) -> {
            if (entity instanceof GunDirectorBlockEntity director) director.tick();
        };
    }
}
