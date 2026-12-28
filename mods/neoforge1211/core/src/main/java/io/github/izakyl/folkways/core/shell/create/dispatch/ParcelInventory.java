package io.github.izakyl.folkways.core.shell.create.dispatch;

import com.simibubi.create.content.logistics.box.PackageItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

record ParcelInventory(IItemHandler handler) implements ShelfInventory {
    @Override
    public int getContainerSize() {
        return handler.getSlots();
    }

    @Override
    public ItemStack getItem(int slot) {
        return handler.getStackInSlot(slot);
    }

    @Override
    public ItemStack extractItem(int slot, int count, boolean simulate) {
        return handler.extractItem(slot, count, simulate);
    }

    static boolean hasOrderData(ItemStack parcel) {
        return PackageItem.hasOrderData(parcel);
    }

    static int slots(IItemHandler handler) {
        return handler.getSlots();
    }

    static ItemStackHandler empty() {
        return new ItemStackHandler(PackageItem.SLOTS);
    }

    static ItemStack insert(IItemHandler handler, ItemStack stack, boolean simulate) {
        return ItemHandlerHelper.insertItem(handler, stack, simulate);
    }

    static ItemStack pack(IItemHandler handler, ItemStack stack) {
        return ItemHandlerHelper.insertItemStacked(handler, stack, false);
    }
}
