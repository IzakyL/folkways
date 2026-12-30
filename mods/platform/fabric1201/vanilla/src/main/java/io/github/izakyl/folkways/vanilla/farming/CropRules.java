package io.github.izakyl.folkways.vanilla.farming;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;

final class CropRules {
    private CropRules() {
    }

    static boolean canGrow(BonemealableBlock plant, LevelReader level, BlockPos at, BlockState state) {
        return plant.isValidBonemealTarget(level, at, state, false);
    }

    static boolean edible(ItemStack stack) {
        return stack.isEdible();
    }

    static float compostChance(ItemStack stack) {
        return ComposterBlock.COMPOSTABLES.getFloat(stack.getItem());
    }
}
