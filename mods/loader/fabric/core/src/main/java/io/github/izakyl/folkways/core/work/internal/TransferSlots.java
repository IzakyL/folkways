package io.github.izakyl.folkways.core.work.internal;

import io.github.izakyl.folkways.core.facility.internal.StorageSlots;
import io.github.izakyl.folkways.core.shell.mixin.SimpleContainerAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

abstract class TransferSlots extends SimpleContainer {
    TransferSlots(int size) {
        super(size);
    }

    static StorageSlots handler(ServerLevel level, BlockPos pos, Direction side) {
        return StorageSlots.find(level, pos, side);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        // A snapshot must preserve even an existing stack above its current insertion limit.
        ((SimpleContainerAccessor) this).folkways$items().set(slot, stack);
        setChanged();
    }
}
