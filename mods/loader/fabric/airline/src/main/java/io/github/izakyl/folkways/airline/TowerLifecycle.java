package io.github.izakyl.folkways.airline;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

abstract class TowerLifecycle extends BlockEntity {
    TowerLifecycle(BlockPos pos, BlockState state) {
        super(AirlineContent.AIRPORT_TOWER_ENTITY.get(), pos, state);
    }

    abstract void loaded();

    abstract void unloaded();

    static void register() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof TowerLifecycle tower) tower.loaded();
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof TowerLifecycle tower) tower.unloaded();
        });
    }
}
