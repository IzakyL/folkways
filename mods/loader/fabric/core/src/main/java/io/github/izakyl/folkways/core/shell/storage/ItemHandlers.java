package io.github.izakyl.folkways.core.shell.storage;

import io.github.izakyl.folkways.core.facility.internal.StorageSlots;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

public final class ItemHandlers {
    private ItemHandlers() {
    }

    public static StorageSlots slots(SlottedStorage<ItemVariant> storage) {
        return storage == null ? null : new StorageSlots(storage.getSlots());
    }

    public static StorageSlots at(ServerLevel level, BlockPos target, Direction side) {
        return StorageSlots.find(level, target, side);
    }
}
