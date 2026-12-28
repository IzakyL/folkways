package io.github.izakyl.folkways.core.resident.api;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

public interface ResidentData {
    CompoundTag serializeNBT(HolderLookup.Provider registries);

    void deserializeNBT(HolderLookup.Provider registries, CompoundTag data);

    static boolean inWorld(Entity entity) {
        return entity.level() instanceof ServerLevel level && level.getEntity(entity.getUUID()) == entity;
    }
}
