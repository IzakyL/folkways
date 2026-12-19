package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingRecipeInput;

final class RecipeInputs {
    private RecipeInputs() {
    }

    static <I extends RecipeInput, T extends Recipe<I>> List<RecipeIndex.Entry<T>> producing(
            RecipeIndex index, RecipeType<T> type, ItemSpec goal) {
        return index.select(type, goal, source -> source.getAllRecipesFor(type).stream()
            .map(RecipeInputs::entry).toList());
    }

    static <T extends Recipe<?>> RecipeIndex.Entry<T> entry(RecipeHolder<T> holder) {
        return new RecipeIndex.Entry<>(holder.id(), holder.value());
    }

    static CraftingInput grid(int width, int height, List<ItemStack> items) {
        return CraftingInput.of(width, height, items);
    }

    static SingleRecipeInput single(ItemStack item) {
        return new SingleRecipeInput(item);
    }

    static SmithingRecipeInput smith(ItemStack template, ItemStack base, ItemStack addition) {
        return new SmithingRecipeInput(template, base, addition);
    }

    static boolean defaultRemainders(CraftingRecipe recipe) {
        try {
            return recipe.getClass().getMethod("getRemainingItems", RecipeInput.class)
                .getDeclaringClass() == Recipe.class;
        } catch (NoSuchMethodException broken) {
            throw new IllegalStateException(broken);
        }
    }
}
