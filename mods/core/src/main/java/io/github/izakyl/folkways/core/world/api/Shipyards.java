package io.github.izakyl.folkways.core.world.api;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a drawing can be built as a moving structure of its own: one laid down in the world and held still until
 * it is launched. Only a structure mod that can make one installs a yard.
 */
public final class Shipyards {

    public interface Yard {
        /**
         * A new structure whose own cell (0, 0, 0) stands at {@code corner}, with room for a drawing of
         * {@code size} from there, already held still. A structure cannot stand empty, so it is laid with its
         * {@code keel} block already in place at its own cell {@code at}.
         */
        Optional<UUID> lay(ServerLevel level, BlockPos corner, Vec3i size, BlockPos at, BlockState keel);

        /** Holds the structure still where it stands; true once it is held. Holding a held one changes nothing. */
        boolean moor(ServerLevel level, UUID structure);

        /** Lets the structure go; it moves as its physics say from here on. */
        void release(ServerLevel level, UUID structure);
    }

    private static volatile Yard yard;

    private Shipyards() {
    }

    public static Runnable install(Yard installed) {
        yard = installed;
        return () -> {
            if (yard == installed) {
                yard = null;
            }
        };
    }

    public static boolean available() {
        return yard != null;
    }

    public static Optional<UUID> lay(ServerLevel level, BlockPos corner, Vec3i size, BlockPos at, BlockState keel) {
        Yard current = yard;
        return current == null ? Optional.empty() : current.lay(level, corner, size, at, keel);
    }

    /** Holds the structure wherever it is loaded; false while it is not. */
    public static boolean moor(MinecraftServer server, UUID structure) {
        Yard current = yard;
        return current != null && WorldSpaces.frame(server, structure)
            .filter(frame -> frame.level() instanceof ServerLevel)
            .map(frame -> current.moor((ServerLevel) frame.level(), structure)).orElse(false);
    }

    public static void release(MinecraftServer server, UUID structure) {
        Yard current = yard;
        if (current != null) {
            WorldSpaces.frame(server, structure).filter(frame -> frame.level() instanceof ServerLevel)
                .ifPresent(frame -> current.release((ServerLevel) frame.level(), structure));
        }
    }
}
