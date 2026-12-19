package io.github.izakyl.folkways.airline;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class AirportTower extends TowerLifecycle {
    UUID dutyColony;
    volatile UUID dutyWork;

    public AirportTower(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    void unloaded() {
        if (level instanceof ServerLevel server) {
            TowerDuty.withdraw(this, server);
        }
    }

    @Override
    void loaded() {
        if (level instanceof ServerLevel server && Airports.validTower(server, worldPosition)) {
            Airports.request(server, worldPosition);
        }
    }
}
