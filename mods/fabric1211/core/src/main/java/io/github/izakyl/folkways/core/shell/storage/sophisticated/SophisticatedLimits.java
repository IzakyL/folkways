package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;

final class SophisticatedLimits {
    private SophisticatedLimits() {
    }

    static int limit(InventoryHandler inventory, int slot, ItemStack stack) {
        return inventory.getStackLimit(slot, stack);
    }
}
