package io.github.izakyl.folkways.core.item.api;

import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

public final class ItemStacks {
    private ItemStacks() {
    }

    public static boolean isDefault(ItemStack stack) {
        return !stack.hasTag() && !stack.save(new CompoundTag()).contains("ForgeCaps");
    }

    public static boolean same(ItemStack first, ItemStack second) {
        return ItemStack.isSameItemSameTags(first, second);
    }

    public static int capacity(Container into, ItemStack stack) {
        return Math.min(into.getMaxStackSize(), stack.getMaxStackSize());
    }

    public static void hurtAndBreak(ItemStack stack, int points, ServerLevel level, LivingEntity user,
            Consumer<Item> broken) {
        Item item = stack.getItem();
        stack.hurtAndBreak(points, user, ignored -> broken.accept(item));
    }

    static boolean known(Container container) {
        if (container instanceof RandomizableContainerBlockEntity loot) {
            return loot.lootTable == null;
        }
        if (container instanceof ContainerEntity vehicle) {
            return vehicle.getLootTable() == null;
        }
        return true;
    }
}
