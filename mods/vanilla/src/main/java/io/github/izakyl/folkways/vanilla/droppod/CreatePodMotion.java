package io.github.izakyl.folkways.vanilla.droppod;

import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.droppod.create.PodLoading;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** Only loaded when Create is available; the pod's two cells are one attached part. */
final class CreatePodMotion {
    record Carrier(UUID entity, BlockPos cell, Vec3 world) {
    }

    private CreatePodMotion() {
    }

    static void install() {
        BlockMovementChecks.registerAttachedCheck((state, level, pos, side) -> {
            if (!(state.getBlock() instanceof PodBlock)) return BlockMovementChecks.CheckResult.PASS;
            Direction other = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                ? Direction.UP : Direction.DOWN;
            var neighbour = pos.relative(side);
            var adjoining = PodLoading.contents(level, neighbour,
                level.getBlockState(neighbour));
            return BlockMovementChecks.CheckResult.of(side == other && state.canStickTo(adjoining));
        });
    }

    static Optional<Carrier> find(ServerLevel level, UUID seat) {
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof AbstractContraptionEntity moving) || moving.getContraption() == null) continue;
            for (var entry : moving.getContraption().getBlocks().entrySet()) {
                var info = entry.getValue();
                if (!PodBlock.lower(info.state()) || info.nbt() == null || !info.nbt().hasUUID("seat")
                    || !seat.equals(info.nbt().getUUID("seat"))) continue;
                Vec3 stored = moving.toGlobalVector(Vec3.atBottomCenterOf(entry.getKey()), 1);
                Vec3 world = WorldSpaces.containing(level, BlockPos.containing(stored))
                    .map(frame -> frame.toWorld(stored.subtract(Vec3.atLowerCornerOf(frame.storageOrigin()))))
                    .orElse(stored);
                return Optional.of(new Carrier(moving.getUUID(), entry.getKey(), world));
            }
        }
        return Optional.empty();
    }
}
