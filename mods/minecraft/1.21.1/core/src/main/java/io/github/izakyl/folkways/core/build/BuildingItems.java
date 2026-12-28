package io.github.izakyl.folkways.core.build;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class BuildingItems {
    private BuildingItems() { }

    static BlockState shortGrass() {
        return Blocks.SHORT_GRASS.defaultBlockState();
    }

    static boolean isFood(ItemStack stack) {
        return stack.has(DataComponents.FOOD);
    }

    static Holder<Enchantment> fortune(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
            .getHolderOrThrow(Enchantments.FORTUNE);
    }
}
