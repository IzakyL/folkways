package io.github.izakyl.folkways.core.facility.api.control;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.neoforged.neoforge.fluids.FluidStack;

public final class FluidResource {
    public static final ResourceKind<FluidStack> KIND = new ResourceKind<>(
        PlatformIds.of("folkways_core", "fluid"), FluidStack.class, FluidStack::isEmpty, FluidStack::copy);

    private FluidResource() {
    }
}
