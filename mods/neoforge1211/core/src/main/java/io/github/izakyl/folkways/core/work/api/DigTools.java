package io.github.izakyl.folkways.core.work.api;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;

public final class DigTools {
    private DigTools() {
    }

    public static ToolNeed axe() {
        return new ToolNeed.Ability(ItemAbilities.AXE_DIG);
    }

    static boolean suitable(ItemStack stack, BlockState state) {
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && stack.canPerformAction(ItemAbilities.PICKAXE_DIG)
            || state.is(BlockTags.MINEABLE_WITH_AXE) && stack.canPerformAction(ItemAbilities.AXE_DIG)
            || state.is(BlockTags.MINEABLE_WITH_SHOVEL) && stack.canPerformAction(ItemAbilities.SHOVEL_DIG)
            || state.is(BlockTags.MINEABLE_WITH_HOE) && stack.canPerformAction(ItemAbilities.HOE_DIG);
    }
}
