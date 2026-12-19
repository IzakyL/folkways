package io.github.izakyl.folkways.core.build;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

final class BuildingItems {
    private BuildingItems() { }

    static boolean isFood(ItemStack stack) {
        return stack.isEdible();
    }

    static Enchantment fortune(ServerLevel level) {
        return Enchantments.BLOCK_FORTUNE;
    }
}
