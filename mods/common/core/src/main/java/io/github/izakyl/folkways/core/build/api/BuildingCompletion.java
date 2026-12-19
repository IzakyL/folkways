package io.github.izakyl.folkways.core.build.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;

/** Extension point for gameplay that accompanies a finished drawing. */
public final class BuildingCompletion {

    public enum Result {
        CREATED, TOO_LARGE, UNLOADED, UNAVAILABLE
    }

    @FunctionalInterface
    public interface Listener {
        Result built(Colony colony, ServerLevel level, BlockPos anchor, Vec3i size);
    }

    private static final List<Listener> LISTENERS = new ArrayList<>();

    private BuildingCompletion() {
    }

    public static Runnable listen(Listener listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    public static Result publish(Colony colony, ServerLevel level, BlockPos anchor, Vec3i size) {
        Result result = Result.UNAVAILABLE;
        for (Listener listener : LISTENERS) {
            Result next = listener.built(colony, level, anchor, size);
            if (priority(next) > priority(result)) {
                result = next;
            }
        }
        return result;
    }
    private static int priority(Result result) {
        return switch (result) {
            case UNAVAILABLE -> 0;
            case CREATED -> 1;
            case UNLOADED -> 2;
            case TOO_LARGE -> 3;
        };
    }
}
