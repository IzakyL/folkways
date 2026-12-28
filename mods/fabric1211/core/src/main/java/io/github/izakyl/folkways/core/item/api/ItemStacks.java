package io.github.izakyl.folkways.core.item.api;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class ItemStacks {
    private ItemStacks() {
    }

    public static boolean isDefault(ItemStack stack) {
        return stack.getComponentsPatch().isEmpty();
    }

    public static boolean same(ItemStack first, ItemStack second) {
        return ItemStack.isSameItemSameComponents(first, second);
    }

    public static int capacity(Container into, ItemStack stack) {
        return into.getMaxStackSize(stack);
    }

    public static void hurtAndBreak(ItemStack stack, int points, ServerLevel level, LivingEntity user,
            Consumer<Item> broken) {
        stack.hurtAndBreak(points, level, user instanceof ServerPlayer player ? player : null, broken);
    }

    static boolean known(Container container) {
        if (container instanceof RandomizableContainer loot && loot.getLootTable() != null) {
            return false;
        }
        return true;
    }
}
