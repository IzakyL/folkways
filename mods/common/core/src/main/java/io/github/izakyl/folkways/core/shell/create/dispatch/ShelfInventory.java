package io.github.izakyl.folkways.core.shell.create.dispatch;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

// A read-only view; transfers keep using the native handler's extraction contract.
interface ShelfInventory extends Container {
    ItemStack extractItem(int slot, int count, boolean simulate);

    default boolean canExtract(Predicate<ItemStack> goods, long count) {
        return extract(goods, count, true).stream().mapToLong(ItemStack::getCount).sum() >= count;
    }

    default List<ItemStack> extract(Predicate<ItemStack> goods, long count, boolean dry) {
        List<ItemStack> taken = new ArrayList<>();
        long left = count;
        for (int slot = 0; slot < getContainerSize() && left > 0; slot++) {
            ItemStack there = getItem(slot);
            if (there.isEmpty() || !goods.test(there)) {
                continue;
            }
            ItemStack out = extractItem(slot, (int) Math.min(left, there.getCount()), dry);
            if (!out.isEmpty()) {
                taken.add(out);
                left -= out.getCount();
            }
        }
        return List.copyOf(taken);
    }

    @Override
    default boolean isEmpty() {
        throw new UnsupportedOperationException();
    }

    @Override
    default ItemStack removeItem(int slot, int count) {
        throw new UnsupportedOperationException();
    }

    @Override
    default ItemStack removeItemNoUpdate(int slot) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void setItem(int slot, ItemStack stack) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void setChanged() {
    }

    @Override
    default boolean stillValid(Player player) {
        return false;
    }

    @Override
    default void clearContent() {
        throw new UnsupportedOperationException();
    }
}
