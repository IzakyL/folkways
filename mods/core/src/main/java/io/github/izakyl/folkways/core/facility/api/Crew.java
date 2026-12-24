package io.github.izakyl.folkways.core.facility.api;

import java.util.Optional;
import net.minecraft.server.level.ServerLevel;

/**
 * A facility's crew: the posts it needs staffed, called to them and let go as one. Every player facility with posts
 * has one; a runtime facility whose posts live outside its definition, such as a vehicle's seats, supplies its own.
 * Each kind says when it stands idle; {@link DefinedFacilities} lets the crew go once it has stood idle for
 * {@link #IDLE_TICKS} while {@link #releaseIdle()} is on.
 */
public interface Crew {

    int IDLE_TICKS = 200;

    /** How many posts the facility has. */
    int posts(ServerLevel level);

    /** How many of them are staffed or have a resident on the way. */
    int staffed(ServerLevel level);

    /** Calls residents to staff the posts now. A refusal is a translation key. */
    Optional<String> board(ServerLevel level);

    /** Lets every post go; their residents go back to work. A refusal is a translation key. */
    Optional<String> leave(ServerLevel level);

    /** Whether the facility has nothing to do, so its crew could go. */
    boolean idle(ServerLevel level);

    boolean releaseIdle();

    void releaseIdle(boolean on);
}
