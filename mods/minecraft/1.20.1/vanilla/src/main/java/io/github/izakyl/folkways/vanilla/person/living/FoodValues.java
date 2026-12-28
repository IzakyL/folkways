package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.vanilla.VanillaHooks;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

final class FoodValues {
    private FoodValues() {
    }

    static int nutrition(FoodProperties food) {
        return food.getNutrition();
    }

    static float saturation(FoodProperties food) {
        return food.getNutrition() * food.getSaturationModifier() * 2;
    }

    static FoodProperties serving(int nutrition, float saturationModifier) {
        return new FoodProperties.Builder().nutrition(nutrition).saturationMod(saturationModifier).build();
    }

    static ItemStack remainder(FoodProperties food, ItemStack stack) {
        return VanillaHooks.remainder(stack);
    }

    static boolean safeEffects(ItemStack stack, FoodProperties food) {
        if (food.getEffects().stream().anyMatch(pair -> pair.getSecond() > 0.0F
                && pair.getFirst().getEffect().getCategory() == MobEffectCategory.HARMFUL)) {
            return false;
        }
        return StewEffects.safe(stack);
    }
}
