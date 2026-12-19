package io.github.izakyl.folkways.core.base;

import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public final class StackIdentity {
    private StackIdentity() {
    }

    public static boolean same(ItemStack left, ItemStack right) {
        return ItemStack.isSameItemSameComponents(left, right);
    }

    public static Optional<ItemStack> read(RegistryAccess registries, Tag item) {
        return ItemStack.parse(registries, item);
    }
}
