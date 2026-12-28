package io.github.izakyl.folkways.core.resident.api;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;

/** Native inventories exposed by a worn kit. Simulating a transfer must leave the inventory unchanged. */
public interface KitStorage {
    interface Slots {
        int getSlots();

        ItemStack getStackInSlot(int slot);

        /** Return the unaccepted remainder without modifying the offered stack. */
        ItemStack insertItem(int slot, ItemStack stack, boolean simulate);

        ItemStack extractItem(int slot, int amount, boolean simulate);

        int getSlotLimit(int slot);

        boolean isItemValid(int slot, ItemStack stack);
    }

    /** Only the resident's pack inventory allows direct replacement, never the installed upgrades. */
    interface MutableSlots extends Slots {
        void setStackInSlot(int slot, ItemStack stack);
    }

    /** Child inventory at a path through the worn root; all mutations must enforce native restrictions. */
    default Optional<Slots> children(ItemStack root, List<Integer> path) {
        return Optional.empty();
    }
}
