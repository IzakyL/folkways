package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Minecraft tick motion shared by the falling entity and the gate reading. */
final class PodFlight {
    private PodFlight() {
    }

    static Vec3 step(Vec3 velocity) {
        return velocity.add(0, -.08, 0).scale(.98);
    }

    static Optional<Vec3> collision(ServerLevel level, Vec3 from, Vec3 to) {
        int samples = Math.max(1, (int) Math.ceil(from.distanceTo(to) * 8));
        for (int i = 1; i <= samples; i++) {
            Vec3 point = from.lerp(to, (double) i / samples);
            if (solid(level, BlockPos.containing(point))) return Optional.of(from.lerp(to, (double) (i - 1) / samples));
            for (var frame : WorldSpaces.frames(level)) {
                BlockPos local = BlockPos.containing(frame.toLocal(point));
                if (frame.bounds().filter(box -> box.isInside(local)).isPresent()
                    && solid(level, frame.storage(local))) {
                    return Optional.of(from.lerp(to, (double) (i - 1) / samples));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean solid(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return !(state.getBlock() instanceof DropPodLauncher || state.getBlock() instanceof PodBlock)
            && !state.getCollisionShape(level, cell).isEmpty();
    }

    static Vec3 landing(ServerLevel level, Vec3 position, Vec3 velocity) {
        for (int tick = 0; tick < 1200 && position.y >= level.getMinBuildHeight(); tick++) {
            velocity = step(velocity);
            Vec3 next = position.add(velocity);
            var hit = collision(level, position, next);
            if (hit.isPresent()) return hit.get();
            position = next;
        }
        return position;
    }
}
