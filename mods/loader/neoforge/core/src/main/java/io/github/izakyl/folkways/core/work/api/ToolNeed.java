package io.github.izakyl.folkways.core.work.api;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbility;

public sealed interface ToolNeed {

    ToolNeed NONE = new None();

    record None() implements ToolNeed {
    }

    record Ability(ItemAbility ability) implements ToolNeed {
        public boolean matches(ItemStack stack) {
            return stack.canPerformAction(ability);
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
        return DigTools.suitable(stack, state);
    }
}
