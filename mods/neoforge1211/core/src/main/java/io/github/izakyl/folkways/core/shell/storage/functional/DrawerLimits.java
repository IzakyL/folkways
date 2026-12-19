package io.github.izakyl.folkways.core.shell.storage.functional;

import com.buuz135.functionalstorage.inventory.BigInventoryHandler;
import net.minecraft.world.item.ItemStack;

final class DrawerLimits {
    private DrawerLimits() {
    }

    static int forItem(BigInventoryHandler inventory, int slot, ItemStack stack) {
        return inventory.getSlotLimit(slot, stack);
    }
}
