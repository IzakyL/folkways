package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/** Optional manual-control observations used by defence, supplies and ordinary resident needs. */
public interface DefenseControl {
    ResourceLocation ID = PlatformIds.of("folkways_core", "defense_control");
    DefenseControl NONE = new DefenseControl() {
    };

    /** The same live order object must be returned until replacement, so supply authority cannot outlive it. */
    interface Order {
        boolean guarding();

        boolean defensiveOnly();

        /** Whether the urge is this order being carried out, rather than a need that breaks into it. */
        boolean carriedOutBy(ResourceLocation urge);

        /** Whether the order keeps personal supplies under squad control between engagements. */
        default boolean squadOrder() {
            return false;
        }

        /** Whether the order can lend its runner to a personal supply trip or meal. */
        default boolean mayResupply() {
            return guarding();
        }

        WorldPos destination();

        void engaging();
    }

    static DefenseControl of(Colony colony) {
        return colony.service(ID, DefenseControl.class).orElse(NONE);
    }

    default Optional<? extends Order> current(UUID resident) {
        return Optional.empty();
    }

    default boolean reserved(UUID resident) {
        return false;
    }

    /** Whether the player has the resident in hand: under an order, or selected for one. */
    default boolean commanded(UUID resident) {
        return current(resident).isPresent() || reserved(resident);
    }

    default boolean squadStandby(UUID resident) {
        return false;
    }
}
