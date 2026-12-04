package io.github.izakyl.folkways.core.world.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Blocks that drive other blocks by link, such as a typewriter and its terminals. Cells here are stored cells; a
 * hub links only to blocks in the same structure as itself. Only an integration that has such blocks installs one.
 */
public final class BlockLinks {

    public interface Linker {
        /** The cells the hub at {@code hub} drives, or nothing when no hub stands there. */
        Optional<List<BlockPos>> links(ServerLevel level, BlockPos hub);

        /** Why {@code target} cannot be linked to the hub, or nothing when it can. */
        Optional<String> refusal(ServerLevel level, BlockPos hub, BlockPos target);

        /** Links the hub to exactly {@code targets}; blocks it lets go of are left as they were before linking. */
        void link(ServerLevel level, BlockPos hub, List<BlockPos> targets);

        /** Every loaded hub in the level that drives something, with its links. */
        Map<BlockPos, List<BlockPos>> hubs(ServerLevel level);
    }

    private static volatile Linker linker;

    private BlockLinks() {
    }

    public static Runnable install(Linker installed) {
        linker = installed;
        return () -> {
            if (linker == installed) {
                linker = null;
            }
        };
    }

    public static Optional<Linker> linker() {
        return Optional.ofNullable(linker);
    }
}
