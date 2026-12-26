package io.github.izakyl.folkways.core.plan.api;

import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

/** Resolve the recipe book's representative product without assembling a synthetic input. */
public final class RecipeDisplays {
    private RecipeDisplays() {
    }

    public static ItemStack result(Recipe<?> recipe, ContextMap context) {
        for (var display : recipe.display()) {
            var result = display.result().resolveForFirstStack(context);
            if (!result.isEmpty()) {
                return result;
            }
        }
        return ItemStack.EMPTY;
    }
}
