package io.github.izakyl.folkways.core.base;

import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public final class StackIdentity {
    private StackIdentity() {
    }

    public static boolean same(ItemStack left, ItemStack right) {
        return ItemStack.isSameItemSameComponents(left, right);
    }

    public static Optional<ItemStack> read(HolderLookup.Provider registries, Tag item) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), item).result();
    }

    public static int hash(ItemStack stack) {
        return ItemStack.hashItemAndComponents(stack);
    }

    public static Tag save(HolderLookup.Provider registries, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
    }

    public static Tag saveOptional(HolderLookup.Provider registries, ItemStack stack) {
        return ItemStack.OPTIONAL_CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack)
            .getOrThrow();
    }

    public static ItemStack readOptional(HolderLookup.Provider registries, CompoundTag data) {
        return ItemStack.OPTIONAL_CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), data)
            .result().orElse(ItemStack.EMPTY);
    }
}
