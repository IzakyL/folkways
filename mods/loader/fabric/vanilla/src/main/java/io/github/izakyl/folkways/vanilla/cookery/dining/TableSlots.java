package io.github.izakyl.folkways.vanilla.cookery.dining;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.TableBlockEntity;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;

final class TableSlots {
    private TableSlots() {
    }

    static int size(TableBlockEntity table) {
        return table.getItems().size();
    }

    static ItemStack get(TableBlockEntity table, int slot) {
        return table.getItems().get(slot);
    }

    static ItemStack remove(TableBlockEntity table, int slot, int count) {
        return ContainerHelper.removeItem(table.getItems(), slot, count);
    }

    static void set(TableBlockEntity table, int slot, ItemStack stack) {
        table.getItems().set(slot, stack);
    }
}
