package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.solve.api.Ballistics;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Minecraft tick motion shared by the falling entity and the gate reading. */
final class PodFlight {
    // A level, stationary gate matches Create: Liberate's default Hellpod descent. Only the
    // additional motion from the moving or tilted deck decays over the course of the fall.
    static final double EJECTION_SPEED = 3;
    private static final double RETENTION = .98;
    private static final Ballistics.Model MODEL =
        new Ballistics.Model(EJECTION_SPEED, EJECTION_SPEED * (1 - RETENTION), RETENTION);

    private PodFlight() {
    }

    static Vec3 step(Vec3 velocity) {
        return Ballistics.nextVelocity(MODEL, velocity);
    }

    static Optional<Vec3> collision(ServerLevel level, Vec3 from, Vec3 to, WorldPos gate) {
        BlockPos opening = gate != null && gate.in(level) ? gate.block(level) : null;
        var frames = WorldSpaces.frames(level);
        int samples = Math.max(1, (int) Math.ceil(from.distanceTo(to) * 8));
        for (int i = 1; i <= samples; i++) {
            Vec3 point = from.lerp(to, (double) i / samples);
            if (solid(level, point, opening)) return Optional.of(from.lerp(to, (double) (i - 1) / samples));
            for (var frame : frames) {
                Vec3 local = frame.toLocal(point);
                BlockPos cell = BlockPos.containing(local);
                if (frame.bounds().filter(box -> box.isInside(cell)).isPresent()
                    && solid(level, local.add(Vec3.atLowerCornerOf(frame.storageOrigin())), opening)) {
                    return Optional.of(from.lerp(to, (double) (i - 1) / samples));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean solid(ServerLevel level, Vec3 point, BlockPos opening) {
        BlockPos cell = BlockPos.containing(point);
        if (!level.hasChunkAt(cell)) return false;
        if (opening != null && (cell.equals(opening) || cell.equals(opening.above()))) {
            return false;
        }
        var state = level.getBlockState(cell);
        Vec3 local = point.subtract(Vec3.atLowerCornerOf(cell));
        return state.getBlock() instanceof DropPodLauncher || state.getCollisionShape(level, cell).toAabbs().stream()
            .anyMatch(shape -> shape.contains(local));
    }

    static Vec3 landing(ServerLevel level, Vec3 position, Vec3 velocity, WorldPos gate) {
        for (int tick = 0; tick < Ballistics.MAX_TICKS && position.y >= level.getMinBuildHeight(); tick++) {
            Vec3 next = position.add(velocity);
            var hit = collision(level, position, next, gate);
            if (hit.isPresent()) return hit.get();
            position = next;
            velocity = step(velocity);
        }
        return position;
    }
}
