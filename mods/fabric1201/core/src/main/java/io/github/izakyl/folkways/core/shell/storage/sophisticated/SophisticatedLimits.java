package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;

final class SophisticatedLimits {
    private SophisticatedLimits() {
    }

    static int limit(InventoryHandler inventory, int slot, ItemStack stack) {
        return inventory.getStackLimit(slot, ItemVariant.of(stack));
    }
}
