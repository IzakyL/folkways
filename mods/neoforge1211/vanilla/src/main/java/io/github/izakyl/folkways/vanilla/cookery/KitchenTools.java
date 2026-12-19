package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModEnchantments;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

public final class KitchenTools {
    private KitchenTools() {
    }

    static FoodProperties serving(FoodProperties nativeBite, double ratio) {
        List<FoodProperties.PossibleEffect> effects = nativeBite.effects().stream()
            .map(effect -> new FoodProperties.PossibleEffect(() -> new MobEffectInstance(effect.effect().getEffect(),
                (int) Math.round(effect.effect().getDuration() * ratio), effect.effect().getAmplifier()),
                effect.probability())).toList();
        return new FoodProperties((int) Math.round(nativeBite.nutrition() * ratio),
            (float) (nativeBite.saturation() * ratio), nativeBite.canAlwaysEat(), nativeBite.eatSeconds(),
            Optional.empty(), effects);
    }

    public static void wear(ServerLevel level, Mob user, ItemStack tool, int points) {
        tool.hurtAndBreak(points, level, user, ignored -> { });
    }

    public static int sweep(ServerLevel level, ItemStack sickle) {
        return level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
            .getHolder(ModEnchantments.SWEEP).map(sickle::getEnchantmentLevel).orElse(0);
    }
}
