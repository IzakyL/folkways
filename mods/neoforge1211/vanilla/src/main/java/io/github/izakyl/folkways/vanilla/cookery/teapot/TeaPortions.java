package io.github.izakyl.folkways.vanilla.cookery.teapot;

import com.github.ysbbbbbb.kaleidoscopecookery.item.TeapotItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class TeaPortions {
    private TeaPortions() {
    }

    static ItemStack peek(ServerLevel level, ItemStack pot) {
        return TeapotItem.getPourOut(pot, level);
    }

    static void pour(ServerLevel level, ItemStack pot) {
        TeapotItem.pourOut(pot, level);
    }
}
