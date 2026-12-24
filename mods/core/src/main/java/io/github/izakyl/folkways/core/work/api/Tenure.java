package io.github.izakyl.folkways.core.work.api;

import net.minecraft.server.level.ServerLevel;

/**
 * Work that keeps its resident, such as standing at a post. The plan, or whoever names the resident, only brings them
 * there: from {@link #manned} on they belong neither to the plan nor to an urge of their own. Needs and the end of the
 * shift ask them to leave, and unless it is pressing they go once {@link #mayLeave} allows it, however long it takes.
 */
public interface Tenure extends Node {

    /** Whether the resident has taken their place, which ends the plan's part in it. */
    boolean manned();

    /** Whether there is still a place to hold; without one the resident is let go at once. */
    boolean stands();

    /** Whether nobody is wanted there any more, though what is under way may still be finished. */
    boolean withdrawn();

    /** Whether the resident would leave nothing half done by going now. */
    boolean mayLeave(ServerLevel level);

    /** Tells whether the resident is about to go: until they do, they finish what is under way but begin nothing new. */
    void leaving(boolean leaving);

    /** The resident turned to a need and comes back after; the place stays theirs. */
    void away();

    void back(ServerLevel level);
}
