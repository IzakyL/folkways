package io.github.izakyl.folkways.core.base;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public final class StackIdentity {
    private StackIdentity() {
    }

    public static boolean same(ItemStack left, ItemStack right) {
        return ItemStack.isSameItemSameTags(left, right);
    }

    public static Optional<ItemStack> read(HolderLookup.Provider registries, Tag item) {
        return item instanceof CompoundTag data ? Optional.of(ItemStack.of(data)) : Optional.empty();
    }

    public static int hash(ItemStack stack) {
        return stack.isEmpty() ? 0 : Objects.hash(stack.getItem(), stack.getTag());
    }

    public static Tag save(HolderLookup.Provider registries, ItemStack stack) {
        return stack.save(new CompoundTag());
    }

    public static Tag saveOptional(HolderLookup.Provider registries, ItemStack stack) {
        return stack.isEmpty() ? new CompoundTag() : save(registries, stack);
    }

    public static ItemStack readOptional(HolderLookup.Provider registries, CompoundTag data) {
        return data.isEmpty() ? ItemStack.EMPTY : ItemStack.of(data);
    }
}
