package io.github.izakyl.folkways.core.build;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class BuildingItems {
    private BuildingItems() { }

    static BlockState shortGrass() {
        return Blocks.GRASS.defaultBlockState();
    }

    static boolean isFood(ItemStack stack) {
        return stack.isEdible();
    }

    static Enchantment fortune(ServerLevel level) {
        return Enchantments.BLOCK_FORTUNE;
    }
}
