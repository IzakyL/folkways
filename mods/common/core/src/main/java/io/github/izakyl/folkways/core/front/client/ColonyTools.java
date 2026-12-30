package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;

/**
 * Whether this client's player can work the colony's tools now, and for which colony. A book in hand gives them, and so
 * does the view from above while an extension keeps it open. Ask {@link HeldBook} only about the book itself.
 */
public final class ColonyTools {

    private ColonyTools() {
    }

    static boolean atHand(Player player) {
        return Overhead.kept() || HeldBook.any(player).isPresent();
    }

    /** The colony the tools reach: the one the player acts for. Empty without the tools or without a colony chosen. */
    public static Optional<UUID> colony(Player player) {
        return atHand(player) ? CurrentColony.id(player) : Optional.empty();
    }
}
