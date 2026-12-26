package io.github.izakyl.folkways.core.facility.api.control;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import net.minecraft.server.level.ServerLevel;

/**
 * What a facility can name at a block: a {@link Control} it operates, or a {@link Motion} sensor it only reads.
 * Resolved afresh from the world whenever needed, on the server thread.
 */
public sealed interface Fitting permits Control, Motion {

    /** The block, or the cell an entity was seen in, that this fitting belongs to. */
    WorldPos anchor();

    /**
     * Which fitting of the block this is, for blocks that have several. Stable while
     * the block stays: it names the fitting in facility data.
     */
    String part();

    /** The moving entity carrying this fitting, if any. */
    default Optional<UUID> entityId() {
        return Optional.empty();
    }

    /** Additional native readings keyed by their suffix. */
    default Map<String, Reading> readings() {
        return Map.of();
    }

    /** How a facility names this fitting. */
    default ControlRef ref() {
        return new ControlRef(anchor(), part());
    }

    /** Whether it can be used now. */
    default boolean valid(ServerLevel level) {
        return anchor().in(level) && level.isLoaded(anchor().block(level));
    }
}
