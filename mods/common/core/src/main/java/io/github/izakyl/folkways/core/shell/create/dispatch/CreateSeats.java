package io.github.izakyl.folkways.core.shell.create.dispatch;

import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

public class CreateSeats implements BlockSeats.Adapter {
    @Override
    public boolean isSeat(ServerLevel level, BlockPos at) {
        return level.isLoaded(at) && level.getBlockState(at).getBlock() instanceof SeatBlock;
    }

    @Override
    public boolean occupied(ServerLevel level, BlockPos seat) {
        return SeatBlock.isSeatOccupied(level, seat);
    }

    @Override
    public boolean seated(ServerLevel level, BlockPos seat, Entity body) {
        Entity vehicle = body.getVehicle();
        return vehicle instanceof SeatEntity && vehicle.blockPosition().equals(seat);
    }

    @Override
    public boolean sit(ServerLevel level, BlockPos seat, Entity body) {
        if (!(level.getBlockState(seat).getBlock() instanceof SeatBlock)
            || occupied(level, seat)) {
            return false;
        }
        SeatBlock.sitDown(level, seat, body);
        return body.isPassenger();
    }

    @Override
    public Optional<UUID> sitting(ServerLevel level, BlockPos seat) {
        for (Entity taken : level.getEntitiesOfClass(SeatEntity.class, new AABB(seat))) {
            for (Entity rider : taken.getPassengers()) {
                return Optional.of(rider.getUUID());
            }
        }
        return Optional.empty();
    }
}
