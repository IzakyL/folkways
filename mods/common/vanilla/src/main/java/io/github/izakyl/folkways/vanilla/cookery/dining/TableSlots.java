package io.github.izakyl.folkways.vanilla.cookery.dining;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.TableBlockEntity;
import net.minecraft.world.item.ItemStack;

final class TableSlots {
    private TableSlots() {
    }

    static int size(TableBlockEntity table) {
        return table.getItems().getSlots();
    }

    static ItemStack get(TableBlockEntity table, int slot) {
        return table.getItems().getStackInSlot(slot);
    }

    static ItemStack remove(TableBlockEntity table, int slot, int count) {
        return table.getItems().extractItem(slot, count, false);
    }

    static void set(TableBlockEntity table, int slot, ItemStack stack) {
        table.getItems().setStackInSlot(slot, stack);
    }
}
