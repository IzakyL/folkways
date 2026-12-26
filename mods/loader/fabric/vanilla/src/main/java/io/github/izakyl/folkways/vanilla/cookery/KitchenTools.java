package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.item.api.ItemStacks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

public final class KitchenTools {
    private KitchenTools() {
    }

    public static void wear(ServerLevel level, Mob user, ItemStack tool, int points) {
        ItemStacks.hurtAndBreak(tool, points, level, user, ignored -> { });
    }
}
