package io.github.izakyl.folkways.core.resident.api;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

// Forge serializes these stores together in a single entity capability.
public interface ResidentData {
    CompoundTag serializeNBT(HolderLookup.Provider registries);

    void deserializeNBT(HolderLookup.Provider registries, CompoundTag data);

    static boolean inWorld(Entity entity) {
        return entity.isAddedToWorld();
    }
}
