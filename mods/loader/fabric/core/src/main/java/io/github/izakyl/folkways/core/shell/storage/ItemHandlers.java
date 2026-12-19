package io.github.izakyl.folkways.core.shell.storage;

import io.github.izakyl.folkways.core.facility.internal.StorageSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

public final class ItemHandlers {
    private ItemHandlers() {
    }

    public static StorageSlots at(ServerLevel level, BlockPos target, Direction side) {
        return StorageSlots.find(level, target, side);
    }
}
