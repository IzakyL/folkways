package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.TaskTools;
import io.github.izakyl.folkways.core.work.internal.BodyRunner;
import io.github.izakyl.folkways.core.work.internal.Kit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Residents just off duty who still have to put away what they carry for the colony, tools on loan included. Needs
 * that can wait are held back for it, but only for so long: with every store full or out of reach the resident goes to
 * its rest with the goods, and puts them away whenever that becomes possible.
 */
final class Handovers {

    private static final long LONGEST = 2_400L;
    // How long nothing may be planned for the goods before nobody waits for it.
    private static final long UNPLANNED = 200L;

    private record Handover(long until, long plannedBy) {
        static final Handover OVER = new Handover(Long.MIN_VALUE, Long.MIN_VALUE);
    }

    private final Map<UUID, Handover> open = new HashMap<>();

    /** Whether the resident, off duty, is still about it. */
    boolean continues(Colony colony, Body body, BodyRunner runner, long now) {
        Handover handover = open.computeIfAbsent(body.id(), ignored -> new Handover(now + LONGEST, now + UNPLANNED));
        if (handover == Handover.OVER) {
            return false;
        }
        boolean about = runner.inHand().isPresent();
        if (now >= handover.until() || !about && (now >= handover.plannedBy()
                || runner.route.isEmpty() && !TaskTools.owes(body.id()) && Kit.of(colony, body).cargoIn(body).isEmpty())) {
            open.put(body.id(), Handover.OVER);
            return false;
        }
        // Work laid out for it that cannot start, as with no room for a tool, does not count as getting on.
        if (about) {
            open.put(body.id(), new Handover(handover.until(), now + UNPLANNED));
        }
        return true;
    }

    /** The resident is back on duty, under the player's control or gone. */
    void end(UUID resident) {
        open.remove(resident);
    }

    void clear() {
        open.clear();
    }
}
