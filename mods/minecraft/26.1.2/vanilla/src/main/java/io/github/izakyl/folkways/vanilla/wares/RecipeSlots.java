package io.github.izakyl.folkways.vanilla.wares;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;

final class RecipeSlots {
    private RecipeSlots() {
    }

    static List<Optional<Ingredient>> grid(CraftingRecipe recipe) {
        if (recipe instanceof ShapedRecipe shaped) {
            return shaped.getIngredients();
        }
        return recipe.placementInfo().ingredients().stream().map(Optional::of).toList();
    }

    @SuppressWarnings("unchecked")
    static <T extends Recipe<?>> Stream<RecipeHolder<T>> recipes(RecipeManager source, RecipeType<T> type) {
        // The public manager exposes a heterogeneous index. Its type key determines T.
        return source.getRecipes().stream()
            .filter(holder -> holder.value().getType() == type)
            .map(holder -> (RecipeHolder<T>) holder);
    }
}
