package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.fabricators_of_create.porting_lib.transfer.item.SlottedStackStorage;
import io.github.izakyl.folkways.core.facility.internal.FabricTransfers;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;

final class SophisticatedSlots {
    private SophisticatedSlots() {
    }

    static int size(SlottedStackStorage slots) {
        return slots.getSlotCount();
    }

    static int limit(InventoryHandler slots, int slot, ItemStack stack) {
        return SophisticatedLimits.limit(slots, slot, stack);
    }

    static boolean valid(SlottedStackStorage slots, int slot, ItemStack stack) {
        return !stack.isEmpty() && slots.isItemValid(slot, ItemVariant.of(stack), stack.getCount());
    }

    static ItemStack insert(SlottedStackStorage slots, int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        var item = ItemVariant.of(stack);
        int count = stack.getCount();
        long moved = FabricTransfers.perform(count, simulate, tx -> slots.insertSlot(slot, item, count, tx));
        return moved == count ? ItemStack.EMPTY : stack.copyWithCount(count - (int) moved);
    }

    static ItemStack extract(SlottedStackStorage slots, int slot, int count, boolean simulate) {
        ItemStack stack = slots.getStackInSlot(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        var item = ItemVariant.of(stack);
        long moved = FabricTransfers.perform(count, simulate, tx -> slots.extractSlot(slot, item, count, tx));
        return moved == 0 ? ItemStack.EMPTY : item.toStack((int) moved);
    }
}
