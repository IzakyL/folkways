package io.github.izakyl.folkways.core.work.api;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public final class DigTools {
    private DigTools() {
    }

    public static ToolNeed axe() {
        return new ToolNeed.Tagged(ItemTags.AXES);
    }

    static boolean suitable(ItemStack stack, BlockState state) {
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && stack.is(ItemTags.PICKAXES)
            || state.is(BlockTags.MINEABLE_WITH_AXE) && stack.is(ItemTags.AXES)
            || state.is(BlockTags.MINEABLE_WITH_SHOVEL) && stack.is(ItemTags.SHOVELS)
            || state.is(BlockTags.MINEABLE_WITH_HOE) && stack.is(ItemTags.HOES);
    }
}
