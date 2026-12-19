package io.github.izakyl.folkways.core.world.api;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class BlockEntityData {
    private BlockEntityData() {
    }

    public static CompoundTag save(HolderLookup.Provider registries, BlockEntity entity) {
        return entity.saveWithFullMetadata(registries);
    }

    public static CompoundTag saveWithoutMetadata(HolderLookup.Provider registries, BlockEntity entity) {
        return entity.saveWithoutMetadata(registries);
    }

    public static void load(HolderLookup.Provider registries, BlockEntity entity, CompoundTag data) {
        entity.loadWithComponents(data, registries);
    }
}
