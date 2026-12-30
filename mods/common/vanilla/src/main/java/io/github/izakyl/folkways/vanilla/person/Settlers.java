package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyViews;
import io.github.izakyl.folkways.core.front.engine.colony.Endorsements;
import io.github.izakyl.folkways.core.world.api.Footing;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Ordinary immigration without a player. Call on the server thread. */
public final class Settlers {

    private Settlers() {
    }

    public static int waiting(Colony colony) {
        return colony.service(PersonContent.ID, PersonPresence.class).map(PersonPresence::waiting).orElse(0);
    }

    /**
     * Admits a waiting settler, possibly with a relative, near the colony's holdings in this level. All the usual
     * requirements apply. A pending admission retries automatically once stock is known. The colony keeps only
     * the latest pending admission, including ones from the book, until it retries or the colony unloads.
     */
    public static Attempt admit(Colony colony, ServerLevel level) {
        return admit(colony, level, Optional.empty());
    }

    /** As above, at these exact feet. An unloaded, wet or obstructed site is refused, including on retry. */
    public static Attempt admit(Colony colony, ServerLevel level, BlockPos feet) {
        return admit(colony, level, Optional.of(feet.immutable()));
    }

    private static Attempt admit(Colony colony, ServerLevel level, Optional<BlockPos> requested) {
        if (Colonies.of(level.getServer(), colony.id()).isEmpty()) {
            return Attempt.refused(ImmigrationRefusal.NO_ROOM_IN_THE_WORLD);
        }
        BlockPos at = requested.or(() -> ColonyViews.of(colony, level)
            .flatMap(view -> Endorsements.doorstep(level, view))).orElse(null);
        if (at == null || !safe(level, at)) {
            return Attempt.refused(ImmigrationRefusal.NO_ROOM_IN_THE_WORLD);
        }
        return Endorsements.apply(colony, PersonContent.ID, Immigration.admit(colony, level, at,
            () -> admit(colony, level, requested)));
    }

    private static boolean safe(ServerLevel level, BlockPos at) {
        if (!level.getWorldBorder().isWithinBounds(at) || !level.isInWorldBounds(at.below())
                || level.isOutsideBuildHeight(at.above()) || !level.isLoaded(at)
                || !Footing.withFeetAt(level, at) || !Footing.holdsAbove(level, at.below())) {
            return false;
        }
        for (BlockPos cell : BlockPos.betweenClosed(at.below(), at.above())) {
            var state = level.getBlockState(cell);
            if (!state.getFluidState().isEmpty() || PersonBody.RESIDENT.get().isBlockDangerous(state)) {
                return false;
            }
        }
        return true;
    }
}
