package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ItemAbilities;

final class CastLineDrawing {
    private CastLineDrawing() {
    }

    static boolean canCast(ItemStack stack) {
        return stack.canPerformAction(ItemAbilities.FISHING_ROD_CAST);
    }
}
