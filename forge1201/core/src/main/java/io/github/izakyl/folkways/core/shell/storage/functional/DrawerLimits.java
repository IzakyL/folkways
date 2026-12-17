package io.github.izakyl.folkways.core.shell.storage.functional;

import com.buuz135.functionalstorage.inventory.BigInventoryHandler;
import net.minecraft.world.item.ItemStack;

final class DrawerLimits {
    private DrawerLimits() {
    }

    static int forItem(BigInventoryHandler inventory, int slot, ItemStack stack) {
        int capacity = inventory.getSlotLimit(slot);
        // The native handler only scales capacity by the item once the drawer has a prototype.
        if (inventory.isCreative() || !inventory.getStoredStacks().get(slot).getStack().isEmpty()) {
            return capacity;
        }
        return (int) Math.min(Integer.MAX_VALUE, (long) capacity * stack.getMaxStackSize() / 64);
    }
}
