package io.github.izakyl.folkways.core.work.internal;

import io.github.izakyl.folkways.core.facility.internal.CapabilityPorts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

abstract class TransferSlots extends SimpleContainer {
    TransferSlots(int size) {
        super(size);
    }

    static IItemHandler handler(ServerLevel level, BlockPos pos, Direction side) {
        return CapabilityPorts.getCapability(level, ForgeCapabilities.ITEM_HANDLER, pos, side);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        // A snapshot must preserve even an existing stack above its current insertion limit.
        items.set(slot, stack);
        setChanged();
    }
}
