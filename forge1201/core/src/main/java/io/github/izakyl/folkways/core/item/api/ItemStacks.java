package io.github.izakyl.folkways.core.item.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

public final class ItemStacks {
    private ItemStacks() {
    }

    public static boolean isDefault(ItemStack stack) {
        return !stack.hasTag() && !stack.save(new CompoundTag()).contains("ForgeCaps");
    }

    static boolean same(ItemStack first, ItemStack second) {
        return ItemStack.isSameItemSameTags(first, second);
    }

    public static int capacity(Container into, ItemStack stack) {
        return Math.min(into.getMaxStackSize(), stack.getMaxStackSize());
    }

    static boolean known(Container container) {
        if (container instanceof RandomizableContainerBlockEntity loot) {
            return loot.lootTable == null;
        }
        if (container instanceof ContainerEntity vehicle) {
            return vehicle.getLootTable() == null;
        }
        if (container instanceof CompoundContainer halves) {
            return Containers.known(halves.container1) && Containers.known(halves.container2);
        }
        return true;
    }
}
