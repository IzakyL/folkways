package io.github.izakyl.folkways.core.resident.internal;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

// Forge serializes these stores together in a single entity capability.
public interface ResidentData {
    CompoundTag serializeNBT(HolderLookup.Provider registries);

    void deserializeNBT(HolderLookup.Provider registries, CompoundTag data);
}
