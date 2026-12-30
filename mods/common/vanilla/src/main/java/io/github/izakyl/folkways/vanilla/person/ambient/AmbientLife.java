package io.github.izakyl.folkways.vanilla.person.ambient;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.Optional;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/** What an ambient resident does with its time. Whoever puts the resident out keeps its hours, its trade and its place. */
@FunctionalInterface
public interface AmbientLife {

    enum Outcome {
        COMPLETED, UNREACHABLE, INTERRUPTED
    }

    /**
     * The next thing to be seen doing, asked whenever the last one has run its time, was cut short by a fight or could
     * not be reached. The same scene again goes on without a break, so sleep is best given in short stretches. Empty
     * leaves the resident standing; it is asked again a second later.
     */
    Optional<AmbientScene> next(ResidentEntity resident);

    /**
     * Called on the server once per scene, before asking for the next one, even for consecutive stretches of sleep.
     * An interruption includes a fight, another goal taking over, death or removal while the scene is running.
     */
    default void finished(ResidentEntity resident, AmbientScene scene, Outcome outcome) {
    }

    /** A confirmed server-side death. A cancelled death does not count. */
    default void died(ResidentEntity resident, DamageSource cause) {
    }

    /** The resident left its server level, including after death, on discard or when its chunk unloaded. */
    default void removed(ResidentEntity resident, Entity.RemovalReason reason) {
    }
}
