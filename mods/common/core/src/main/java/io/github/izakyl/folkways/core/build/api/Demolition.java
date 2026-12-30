package io.github.izakyl.folkways.core.build.api;

import io.github.izakyl.folkways.core.build.DistrictDemolition;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/**
 * Takes down one recorded building by id. Call on the server thread. Only blocks whose states still match the
 * record are candidates. Cells shared with another building are left alone. The comparison covers block states,
 * not block entity data such as chest contents.
 *
 * <p>Both successful calls retire the record and undo its script's changes immediately, as when clearing a right
 * of way. A refusal leaves the record in place.
 */
public final class Demolition {

    public enum Result {
        QUEUED, REMOVED, UNKNOWN_BUILDING, WRONG_DIMENSION, UNLOADED, NO_MATCHING_BLOCKS, ORDER_REFUSED
    }

    private Demolition() {
    }

    /** Files work for residents. They skip blocks that change again before they get there. */
    public static Result queue(Colony colony, ServerLevel level, UUID building) {
        return DistrictDemolition.demolish(colony, level, building, false);
    }

    /** Clears matching blocks immediately, without drops. */
    public static Result removeNow(Colony colony, ServerLevel level, UUID building) {
        return DistrictDemolition.demolish(colony, level, building, true);
    }
}
