package io.github.izakyl.folkways.core.shell.create.dispatch;

import com.simibubi.create.content.logistics.box.PackageItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

final class ParcelInventory {
    private ParcelInventory() {
    }

    static boolean hasOrderData(ItemStack parcel) {
        return PackageItem.hasOrderData(parcel);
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
