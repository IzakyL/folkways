package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.resident.api.Body;
import net.minecraft.resources.ResourceLocation;

/**
 * Something a resident draws along that outlives the work it was taken up for, such as a cart. What a single node
 * takes hold of is its holding's to release; this is let go when the resident turns to something else. Whether it is
 * held is read from the world each time, so nothing has to be restored after a reload.
 */
public interface Tether {

    /** What a resident turns to. */
    enum Turn {
        /** A need of its own, or anything else it breaks off the work in hand for. */
        NEED,
        /** Only passing the time, until there is work again. */
        PASTIME,
        /** An order of the player's. */
        ORDER,
        /** Being outside its working hours with no order to carry out. Told again and again while that lasts. */
        OFF_DUTY,
        /** Leaving the colony. */
        DEPARTURE
    }

    ResourceLocation id();

    boolean holds(Body body);

    boolean keeps(Turn turn);

    /** Lets go where the resident stands, at once; without effect when nothing is held. */
    void letGo(Body body);
}
