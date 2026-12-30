package io.github.izakyl.folkways.vanilla.farming;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

final class CropRules {
    private CropRules() {
    }

    static boolean canGrow(BonemealableBlock plant, LevelReader level, BlockPos at, BlockState state) {
        return plant.isValidBonemealTarget(level, at, state, BonemealSource.INTERACTION);
    }

    static boolean edible(ItemStack stack) {
        return stack.has(DataComponents.FOOD);
    }

    static float compostChance(ItemStack stack) {
        var compostable = stack.get(DataComponents.COMPOSTABLE);
        if (compostable == null) return 0;
        if (compostable.layers() instanceof ResolvableInt.Constant fixed) {
            return fixed.value() > 0 ? 1 : 0;
        }
        // Planning has no world or interaction context. Only assign average costs to the
        // built-in distributions, never consume a seed with an unknown layer provider.
        if (compostable.layers() instanceof ResolvableInt.Reference reference) {
            return switch (reference.key().identifier().toString()) {
                case "minecraft:compostable/low" -> 0.30f;
                case "minecraft:compostable/low_medium" -> 0.50f;
                case "minecraft:compostable/medium" -> 0.65f;
                case "minecraft:compostable/medium_high" -> 0.85f;
                case "minecraft:compostable/always_add_one" -> 1;
                default -> 0;
            };
        }
        return 0;
    }
}
