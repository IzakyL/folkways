package io.github.izakyl.folkways.core.shell.storage.functional;

import com.buuz135.functionalstorage.block.tile.CompactingDrawerTile;
import com.buuz135.functionalstorage.block.tile.ControllableDrawerTile;
import com.buuz135.functionalstorage.inventory.BigInventoryHandler;
import com.buuz135.functionalstorage.inventory.CompactingInventoryHandler;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;

final class DrawerLimits {
    private DrawerLimits() {
    }

    static CompactingInventoryHandler compacting(ControllableDrawerTile<?> tile) {
        return tile instanceof CompactingDrawerTile drawer ? drawer.getHandler() : null;
    }

    static boolean valid(BigInventoryHandler inventory, int slot, ItemStack stack) {
        return inventory.isItemValid(slot, ItemResource.of(stack));
    }

    static int forItem(BigInventoryHandler inventory, int slot, ItemStack stack) {
        return inventory.getSlotLimit(slot, ItemResource.of(stack));
    }
}
