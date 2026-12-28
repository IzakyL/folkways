package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.shell.storage.CellPort;
import io.github.izakyl.folkways.core.shell.storage.ItemHandlers;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** The combined inventory of an item vault, asked for at its controller. */
public final class VaultSlots {
    private VaultSlots() {
    }

    static List<CellPort.Cell> of(ServerLevel level, BlockPos controller) {
        return ItemHandlers.at(level, controller, null) instanceof IItemHandlerModifiable inventory
            ? IntStream.range(0, inventory.getSlots()).mapToObj(slot -> ItemHandlers.cell(inventory, slot, 1)).toList()
            : List.of();
    }

    /** How many items the vault holds, or could hold; -1 when it has no inventory now. */
    public static long total(ServerLevel level, BlockPos controller, boolean capacity) {
        IItemHandler inventory = ItemHandlers.at(level, controller, null);
        if (inventory == null) {
            return -1;
        }
        long count = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            count += capacity ? inventory.getSlotLimit(slot) : inventory.getStackInSlot(slot).getCount();
        }
        return count;
    }
}
