package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.vanilla.VanillaHooks;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SuspiciousStewEffects;

final class FoodValues {
    private FoodValues() {
    }

    static int nutrition(FoodProperties food) {
        return food.nutrition();
    }

    static float saturation(FoodProperties food) {
        return food.saturation();
    }

    static FoodProperties serving(int nutrition, float saturationModifier) {
        return new FoodProperties.Builder().nutrition(nutrition).saturationModifier(saturationModifier).build();
    }

    static ItemStack remainder(FoodProperties food, ItemStack stack) {
        return food.usingConvertsTo().map(ItemStack::copy).orElseGet(() -> VanillaHooks.remainder(stack));
    }

    static boolean safeEffects(ItemStack stack, FoodProperties food) {
        if (food.effects().stream().anyMatch(effect -> effect.probability() > 0.0F
                && effect.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL)) {
            return false;
        }
        return stack.getOrDefault(DataComponents.SUSPICIOUS_STEW_EFFECTS, SuspiciousStewEffects.EMPTY)
            .effects().stream().noneMatch(effect -> effect.effect().value().getCategory() == MobEffectCategory.HARMFUL);
    }
}
