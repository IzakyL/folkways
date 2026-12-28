package io.github.izakyl.folkways.airline;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class AirportTower extends TowerLifecycle {
    UUID dutyColony;

    public AirportTower(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    void unloaded() {
        TowerDuty.detach(this);
    }

    @Override
    void loaded() {
        if (level instanceof ServerLevel server && Airports.validTower(server, worldPosition)) {
            Airports.request(server, worldPosition);
        }
    }
}
