package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.resident.api.Body;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The tethers gameplay modules declare, let go of together whenever a resident turns to something else. */
public final class Tethers {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-labor");
    private static final Ledger<Tether> DECLARED = new Ledger<>("a tether", Tether::id);

    private Tethers() {
    }

    public static void register(Tether tether) {
        DECLARED.claim(tether);
    }

    /** A tether that fails to let go never keeps the resident from what it turns to. */
    public static void turning(Body body, Tether.Turn turn) {
        for (Tether tether : DECLARED.values()) {
            try {
                if (!tether.keeps(turn) && tether.holds(body)) {
                    tether.letGo(body);
                }
            } catch (RuntimeException | LinkageError broken) {
                LOGGER.error("tether {} threw letting go of {} for {}", tether.id(), body.id(), turn, broken);
            }
        }
    }
}
