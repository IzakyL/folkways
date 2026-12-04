package io.github.izakyl.folkways.vanilla.droppod;

import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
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
            return BlockMovementChecks.CheckResult.of(side == other && state.canStickTo(level.getBlockState(pos.relative(side))));
        });
    }

    static Optional<Carrier> find(ServerLevel level, PodBlock.Kind kind, Vec3 previous, UUID carrier, BlockPos cell) {
        Carrier closest = null;
        double distance = 4;
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof AbstractContraptionEntity moving) || moving.getContraption() == null) continue;
            if (carrier != null && !carrier.equals(moving.getUUID())) continue;
            for (var entry : moving.getContraption().getBlocks().entrySet()) {
                if (cell != null && !cell.equals(entry.getKey())) continue;
                var state = entry.getValue().state();
                if (!PodBlock.lower(state) || ((PodBlock) state.getBlock()).kind() != kind) continue;
                Vec3 stored = moving.toGlobalVector(Vec3.atBottomCenterOf(entry.getKey()), 1);
                Vec3 world = WorldSpaces.containing(level, BlockPos.containing(stored))
                    .map(frame -> frame.toWorld(stored.subtract(Vec3.atLowerCornerOf(frame.storageOrigin()))))
                    .orElse(stored);
                double error = previous.distanceToSqr(world);
                if (carrier != null || error < distance) {
                    closest = new Carrier(moving.getUUID(), entry.getKey(), world);
                    distance = error;
                }
            }
        }
        return Optional.ofNullable(closest);
    }
}
