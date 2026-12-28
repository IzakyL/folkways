package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.item.api.ItemStacks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/** A native inventory may expose aggregate transactions or individually addressable slots. */
interface ItemTransfers {
    List<ItemStack> contents();

    ItemStack deposit(ItemStack offered, boolean simulate);

    ItemStack draw(ItemStack wanted, boolean simulate);

    interface Slots extends ItemTransfers {
        int getSlots();

        ItemStack getStackInSlot(int slot);

        ItemStack insertItem(int slot, ItemStack offered, boolean simulate);

        ItemStack extractItem(int slot, int amount, boolean simulate);

        @Override
        default List<ItemStack> contents() {
            List<ItemStack> stacks = new ArrayList<>();
            for (int slot = 0; slot < getSlots(); slot++) {
                ItemStack stack = getStackInSlot(slot);
                if (!stack.isEmpty()) {
                    stacks.add(stack.copy());
                }
            }
            return List.copyOf(stacks);
        }

        @Override
        default ItemStack deposit(ItemStack offered, boolean simulate) {
            ItemStack left = offered.copy();
            for (int slot = 0; slot < getSlots() && !left.isEmpty(); slot++) {
                left = insertItem(slot, left, simulate);
            }
            return offered.copyWithCount(offered.getCount() - left.getCount());
        }

        @Override
        default ItemStack draw(ItemStack wanted, boolean simulate) {
            int left = wanted.getCount();
            for (int slot = 0; slot < getSlots() && left > 0; slot++) {
                if (ItemStacks.same(getStackInSlot(slot), wanted)) {
                    left -= extractItem(slot, left, simulate).getCount();
                }
            }
            return wanted.copyWithCount(wanted.getCount() - left);
        }
    }
}
