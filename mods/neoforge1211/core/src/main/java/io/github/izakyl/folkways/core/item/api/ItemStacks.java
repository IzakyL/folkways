package io.github.izakyl.folkways.core.item.api;

import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;

public final class ItemStacks {
    private ItemStacks() {
    }

    public static boolean isDefault(ItemStack stack) {
        return stack.getComponentsPatch().isEmpty();
    }

    static boolean same(ItemStack first, ItemStack second) {
        return ItemStack.isSameItemSameComponents(first, second);
    }

    public static int capacity(Container into, ItemStack stack) {
        return into.getMaxStackSize(stack);
    }

    static boolean known(Container container) {
        if (container instanceof RandomizableContainer loot && loot.getLootTable() != null) {
            return false;
        }
        if (container instanceof CompoundContainer) {
            var halves = (Containers.Parts) container;
            return Containers.known(halves.folkways$first()) && Containers.known(halves.folkways$second());
        }
        return true;
    }
}
