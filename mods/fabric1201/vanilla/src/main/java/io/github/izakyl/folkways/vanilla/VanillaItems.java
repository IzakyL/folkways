package io.github.izakyl.folkways.vanilla;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class VanillaItems {
    private VanillaItems() {
    }

    static FoodProperties food(ItemStack stack) {
        return stack.getItem().getFoodProperties();
    }

    public static BlockBehaviour.Properties barrel() {
        return BlockBehaviour.Properties.copy(Blocks.BARREL);
    }
}
