package io.github.izakyl.folkways.airline;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

abstract class TowerLifecycle extends BlockEntity {
    TowerLifecycle(BlockPos pos, BlockState state) {
        super(AirlineContent.AIRPORT_TOWER_ENTITY.get(), pos, state);
    }

    abstract void loaded();

    abstract void unloaded();

    @Override
    public void setRemoved() {
        unloaded();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        unloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        loaded();
    }
}
