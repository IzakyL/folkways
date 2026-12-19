package io.github.izakyl.folkways.core.work.api;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public sealed interface ToolNeed {

    ToolNeed NONE = new None();

    record None() implements ToolNeed {
    }

    record Ability(java.util.function.Predicate<ItemStack> ability) implements ToolNeed {
        public boolean matches(ItemStack stack) {
            return ability.test(stack);
        }
    }

    record SuitableFor(BlockState state) implements ToolNeed {
    }

    record Tagged(TagKey<Item> tag) implements ToolNeed {
    }

    static boolean suitable(ItemStack stack, BlockState state) {
        if (state.requiresCorrectToolForDrops()) {
            return stack.isCorrectToolForDrops(state);
        }
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && stack.is(ItemTags.PICKAXES)
            || state.is(BlockTags.MINEABLE_WITH_AXE) && stack.is(ItemTags.AXES)
            || state.is(BlockTags.MINEABLE_WITH_SHOVEL) && stack.is(ItemTags.SHOVELS)
            || state.is(BlockTags.MINEABLE_WITH_HOE) && stack.is(ItemTags.HOES);
    }
}
