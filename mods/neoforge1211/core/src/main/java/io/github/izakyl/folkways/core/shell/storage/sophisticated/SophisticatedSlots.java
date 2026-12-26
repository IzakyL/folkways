package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;

final class SophisticatedSlots {
    private SophisticatedSlots() {
    }

    static int size(IItemHandler slots) {
        return slots.getSlots();
    }

    static int limit(InventoryHandler slots, int slot, ItemStack stack) {
        return slots.getStackLimit(slot, stack);
    }

    static boolean valid(IItemHandler slots, int slot, ItemStack stack) {
        return slots.isItemValid(slot, stack);
    }

    static ItemStack insert(IItemHandler slots, int slot, ItemStack stack, boolean simulate) {
        return slots.insertItem(slot, stack, simulate);
    }

    static ItemStack extract(IItemHandler slots, int slot, int count, boolean simulate) {
        return slots.extractItem(slot, count, simulate);
    }
}
