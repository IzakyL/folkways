package io.github.izakyl.folkways.vanilla;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class VanillaItems {
    private VanillaItems() {
    }

    static FoodProperties food(ItemStack stack) {
        return stack.get(DataComponents.FOOD);
    }

    public static BlockBehaviour.Properties barrel() {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.BARREL);
    }
}
