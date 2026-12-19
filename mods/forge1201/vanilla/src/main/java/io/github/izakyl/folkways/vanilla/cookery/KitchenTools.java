package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModEnchantments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

public final class KitchenTools {
    private KitchenTools() {
    }

    public static void wear(ServerLevel level, Mob user, ItemStack tool, int points) {
        tool.hurtAndBreak(points, user, ignored -> { });
    }

    public static int sweep(ServerLevel level, ItemStack sickle) {
        return sickle.getEnchantmentLevel(ModEnchantments.SWEEP.get());
    }
}
