package io.github.izakyl.folkways.core.testing;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;

/**
 * A day clock a test asks for on behalf of one colony, handed back when the fixture that took it closes.
 *
 * <p>The world's own {@code doDaylightCycle} rule belongs to every colony in the world and is read on any thread,
 * so a test that moved it could be read by a neighbour it never meant to reach. This asks the schedule gate for
 * one colony instead, and a colony is minted and razed with the fixture that owns it, so nothing outlives the
 * test. The batch guard says so if one is left behind.
 */
public final class DayClock implements AutoCloseable {

    private final Colony colony;
    private final Boolean was;

    private DayClock(Colony colony, boolean cycles) {
        this.colony = colony;
        this.was = ScheduleGate.forcedCycles(colony);
        ScheduleGate.forceCycles(colony, cycles);
    }

    /** Asks for the day clock this colony's residents are read against, whatever the world's own rule says. */
    public static DayClock of(Colony colony, boolean cycles) {
        return new DayClock(colony, cycles);
    }

    @Override
    public void close() {
        ScheduleGate.forceCycles(colony, was);
    }
}
