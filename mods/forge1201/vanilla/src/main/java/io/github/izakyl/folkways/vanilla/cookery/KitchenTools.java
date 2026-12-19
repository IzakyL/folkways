package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModEnchantments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

public final class KitchenTools {
    private KitchenTools() {
    }

    static FoodProperties serving(FoodProperties nativeBite, double ratio) {
        var food = new FoodProperties.Builder()
            .nutrition((int) Math.round(nativeBite.getNutrition() * ratio))
            .saturationMod(nativeBite.getSaturationModifier());
        if (nativeBite.canAlwaysEat()) {
            food.alwaysEat();
        }
        if (nativeBite.isFastFood()) {
            food.fast();
        }
        for (var effect : nativeBite.getEffects()) {
            var instance = effect.getFirst();
            food.effect(() -> new net.minecraft.world.effect.MobEffectInstance(instance.getEffect(),
                (int) Math.round(instance.getDuration() * ratio), instance.getAmplifier()), effect.getSecond());
        }
        return food.build();
    }

    public static void wear(ServerLevel level, Mob user, ItemStack tool, int points) {
        tool.hurtAndBreak(points, user, ignored -> { });
    }

    public static int sweep(ServerLevel level, ItemStack sickle) {
        return sickle.getEnchantmentLevel(ModEnchantments.SWEEP.get());
    }
}
