package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;

final class SophisticatedSlots {
    private SophisticatedSlots() {
    }

    static int size(ResourceHandler<ItemResource> slots) {
        return slots.size();
    }

    static int limit(InventoryHandler slots, int slot, ItemStack stack) {
        return (int) Math.min(Integer.MAX_VALUE, slots.getCapacityAsLong(slot, ItemResource.of(stack)));
    }

    static boolean valid(ResourceHandler<ItemResource> slots, int slot, ItemStack stack) {
        return !stack.isEmpty() && slots.isValid(slot, ItemResource.of(stack));
    }

    static ItemStack insert(ResourceHandler<ItemResource> slots, int slot, ItemStack stack, boolean simulate) {
        return IItemHandler.of(slots).insertItem(slot, stack, simulate);
    }

    static ItemStack extract(ResourceHandler<ItemResource> slots, int slot, int count, boolean simulate) {
        return IItemHandler.of(slots).extractItem(slot, count, simulate);
    }
}
