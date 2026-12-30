package io.github.izakyl.folkways.core.shell.create;

import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import io.github.izakyl.folkways.core.shell.storage.CellPort;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** The combined inventory of an item vault, asked for at its controller. */
public final class VaultSlots {
    private VaultSlots() {
    }

    private static Storage<ItemVariant> storage(ServerLevel level, BlockPos controller) {
        return level.getBlockEntity(controller) instanceof ItemVaultBlockEntity vault ? vault.getItemStorage(null) : null;
    }

    static List<CellPort.Cell> of(ServerLevel level, BlockPos controller) {
        Storage<ItemVariant> inventory = storage(level, controller);
        List<CellPort.Cell> cells = new ArrayList<>();
        if (inventory != null) {
            for (StorageView<ItemVariant> view : inventory) {
                if (!(view instanceof SingleSlotStorage<ItemVariant> slot)) {
                    return List.of();
                }
                cells.add(new Slot(slot));
            }
        }
        return cells;
    }

    /** How many items the vault holds, or could hold; -1 when it has no inventory now. */
    public static long total(ServerLevel level, BlockPos controller, boolean capacity) {
        Storage<ItemVariant> inventory = storage(level, controller);
        if (inventory == null) {
            return -1;
        }
        long count = 0;
        for (StorageView<ItemVariant> view : inventory) {
            count += capacity ? view.getCapacity() : view.getAmount();
        }
        return count;
    }

    private record Slot(SingleSlotStorage<ItemVariant> slot) implements CellPort.Cell {
        @Override
        public ItemStack prototype() {
            return slot.isResourceBlank() ? ItemStack.EMPTY : slot.getResource().toStack(1);
        }

        @Override
        public int count() {
            return Math.toIntExact(slot.getAmount());
        }

        @Override
        public int limit(ItemStack stack) {
            return (int) Math.min(slot.getCapacity(), stack.getMaxStackSize());
        }

        @Override
        public boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) {
                return false;
            }
            // Asked of an emptied slot, as what it holds now is no part of the question.
            try (var trial = Transaction.openNested(Transaction.getCurrentUnsafe())) {
                empty(trial);
                return slot.insert(ItemVariant.of(stack), 1, trial) == 1;
            }
        }

        @Override
        public void write(ItemStack prototype, int count) {
            try (var change = Transaction.openNested(Transaction.getCurrentUnsafe())) {
                empty(change);
                if (count > 0 && slot.insert(ItemVariant.of(prototype), count, change) != count) {
                    throw new IllegalStateException("Vault slot refused " + count + " " + prototype);
                }
                change.commit();
            }
        }

        private void empty(Transaction change) {
            if (!slot.isResourceBlank()) {
                slot.extract(slot.getResource(), slot.getAmount(), change);
            }
        }
    }
}
