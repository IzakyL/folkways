package io.github.izakyl.folkways.core.work.internal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

abstract class TransferSlots extends SimpleContainer {
    TransferSlots(int size) {
        super(size);
    }

    static IItemHandler handler(ServerLevel level, BlockPos pos, Direction side) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        // A snapshot must preserve even an existing stack above its current insertion limit.
        getItems().set(slot, stack);
        setChanged();
    }
}
