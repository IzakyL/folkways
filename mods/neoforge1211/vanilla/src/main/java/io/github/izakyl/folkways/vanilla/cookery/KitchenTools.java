package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModEnchantments;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

public final class KitchenTools {
    private KitchenTools() {
    }

    public static void wear(ServerLevel level, Mob user, ItemStack tool, int points) {
        tool.hurtAndBreak(points, level, user, ignored -> { });
    }

    public static int sweep(ServerLevel level, ItemStack sickle) {
        return level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
            .getHolder(ModEnchantments.SWEEP).map(sickle::getEnchantmentLevel).orElse(0);
    }
}
