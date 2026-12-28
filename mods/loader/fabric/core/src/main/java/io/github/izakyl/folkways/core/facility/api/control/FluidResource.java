package io.github.izakyl.folkways.core.facility.api.control;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.Objects;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;

/** Fabric fluid amounts are in droplets. Keep fractional millibuckets and all variant data intact. */
public record FluidResource(FluidVariant variant, long amount) {
    public static final ResourceKind<FluidResource> KIND = new ResourceKind<>(
        PlatformIds.of("folkways_core", "fluid"), FluidResource.class, FluidResource::isEmpty, value -> value);

    public FluidResource {
        Objects.requireNonNull(variant, "variant");
        if (amount < 0 || (amount > 0 && variant.isBlank())) {
            throw new IllegalArgumentException("Invalid fluid amount or variant");
        }
    }

    public boolean isEmpty() {
        return amount == 0;
    }
}
