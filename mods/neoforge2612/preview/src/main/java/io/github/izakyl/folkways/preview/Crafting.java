package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.base.StackIdentity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

public final class Crafting {
    // Each datapack reload replaces the recipe map. Do not retain old worlds or scan every tick.
    private static final Map<RecipeMap, Map<Item, List<Plan>>> INDEX = new WeakHashMap<>();

    private Crafting() {
    }

    public static List<List<Predicate<ItemStack>>> recipes(ServerLevel level, ItemStack target) {
        return candidates(level, target).stream().map(Plan::slots).toList();
    }

    public static ItemStack assemble(ServerLevel level, List<ItemStack> inputs, ItemStack target) {
        if (inputs.isEmpty() || inputs.size() > 9) {
            return ItemStack.EMPTY;
        }
        for (Plan plan : candidates(level, target)) {
            CraftingInput grid = plan.grid(inputs);
            CraftingRecipe recipe = plan.recipe();
            if (grid.isEmpty() || !recipe.matches(grid, level)
                || recipe.getRemainingItems(grid).stream().anyMatch(stack -> !stack.isEmpty())) {
                continue;
            }
            ItemStack result = recipe.assemble(grid);
            if (StackIdentity.same(result, target)) {
                return result;
            }
        }
        return ItemStack.EMPTY;
    }

    private static synchronized List<Plan> candidates(ServerLevel level, ItemStack target) {
        if (target.isEmpty() || !target.isItemEnabled(level.enabledFeatures())) {
            return List.of();
        }
        RecipeMap recipes = level.getServer().getRecipeManager().recipeMap();
        return INDEX.computeIfAbsent(recipes, Crafting::index).getOrDefault(target.getItem(), List.of())
            .stream().filter(plan -> StackIdentity.same(plan.result(), target)).toList();
    }

    private static Map<Item, List<Plan>> index(RecipeMap recipes) {
        var index = new HashMap<Item, List<Plan>>();
        for (var holder : recipes.byType(RecipeType.CRAFTING)) {
            CraftingRecipe recipe = holder.value();
            // Both exact vanilla classes assemble a fixed template independent of the input.
            if (recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class) {
                continue;
            }
            if (recipe instanceof ShapedRecipe shaped && (shaped.getWidth() > 3 || shaped.getHeight() > 3)) {
                continue;
            }
            List<Ingredient> ingredients = recipe.placementInfo().ingredients();
            if (ingredients.isEmpty() || ingredients.size() > 9 || !ingredients.stream().allMatch(Crafting::usable)) {
                continue;
            }
            ItemStack result = recipe.assemble(CraftingInput.EMPTY);
            List<Predicate<ItemStack>> slots = ingredients.stream().map(Crafting::slot).toList();
            index.computeIfAbsent(result.getItem(), ignored -> new ArrayList<>()).add(new Plan(recipe, result, slots));
        }
        return index;
    }

    private static boolean usable(Ingredient ingredient) {
        return !ingredient.isCustom() && ingredient.getValues().stream()
            .anyMatch(item -> item.value().getDefaultInstance().getCraftingRemainder() == null);
    }

    private static Predicate<ItemStack> slot(Ingredient ingredient) {
        return stack -> !stack.isEmpty() && ingredient.test(stack) && stack.getCraftingRemainder() == null;
    }

    private record Plan(CraftingRecipe recipe, ItemStack result, List<Predicate<ItemStack>> slots) {
        CraftingInput grid(List<ItemStack> inputs) {
            if (inputs.size() != slots.size()) {
                return CraftingInput.EMPTY;
            }
            // Restore gaps in shaped recipes. Shapeless ingredients fill rows of up to three.
            var layout = recipe.placementInfo().slotsToIngredientIndex();
            int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : Math.min(3, layout.size());
            int height = (layout.size() + width - 1) / width;
            var items = NonNullList.withSize(width * height, ItemStack.EMPTY);
            for (int cell = 0; cell < layout.size(); cell++) {
                int index = layout.getInt(cell);
                if (index != PlacementInfo.EMPTY_SLOT) {
                    ItemStack input = inputs.get(index).copyWithCount(1);
                    if (!slots.get(index).test(input)) {
                        return CraftingInput.EMPTY;
                    }
                    items.set(cell, input);
                }
            }
            return CraftingInput.of(width, height, items);
        }
    }
}
