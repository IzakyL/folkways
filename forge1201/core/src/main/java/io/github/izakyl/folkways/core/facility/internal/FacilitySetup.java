package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.Lease;
import io.github.izakyl.folkways.core.shell.neoforge.VanillaControls;
import io.github.izakyl.folkways.core.shell.neoforge.VanillaMechanisms;

public final class FacilitySetup {

    private FacilitySetup() {
    }

    public static void install() {
        Lease.install();
        VanillaControls.install();
        WorldProbes.install();
        VanillaMechanisms.install();
        CapabilityPorts.install();
    }
}
