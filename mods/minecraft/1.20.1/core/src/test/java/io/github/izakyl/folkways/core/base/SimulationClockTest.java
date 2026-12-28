package io.github.izakyl.folkways.core.base;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class SimulationClockTest {
    @Test
    public void forgeWithoutAnAgentAlwaysAdvances() {
        // The test runtime contains Forge alone. No server lookup is needed without the optional clock.
        assertTrue(SimulationClock.advances(null));
    }
}
