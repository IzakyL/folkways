package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.base.StackIdentity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

public final class Crafting {
    private Crafting() {
    }

    public static List<List<Predicate<ItemStack>>> recipes(ServerLevel level, ItemStack target) {
        var result = new ArrayList<List<Predicate<ItemStack>>>();
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!eligible(level, recipe, target)) {
                continue;
            }
            var slots = new ArrayList<Predicate<ItemStack>>();
            for (var ingredient : recipe.getIngredients()) {
                if (ingredient.isEmpty()) {
                    continue;
                }
                if (Arrays.stream(ingredient.getItems()).noneMatch(Crafting::consumable)) {
                    slots.clear();
                    break;
                }
                slots.add(stack -> ingredient.test(stack) && consumable(stack));
            }
            if (!slots.isEmpty()) {
                result.add(List.copyOf(slots));
            }
        }
        return List.copyOf(result);
    }

    private static boolean consumable(ItemStack stack) {
        return !stack.isEmpty() && stack.getRecipeRemainder().isEmpty();
    }

    private static boolean eligible(ServerLevel level, CraftingRecipe recipe, ItemStack target) {
        // Exclude custom recipe subclasses with dynamic results or nonstandard costs.
        return (recipe.getClass() == ShapedRecipe.class || recipe.getClass() == ShapelessRecipe.class)
            && recipe.canCraftInDimensions(3, 3) && !target.isEmpty()
            && StackIdentity.same(recipe.getResultItem(level.registryAccess()), target)
            && !recipe.isIncomplete();
    }

    public static ItemStack assemble(ServerLevel level, List<ItemStack> inputs, ItemStack target) {
        if (inputs.isEmpty() || inputs.size() > 9) {
            return ItemStack.EMPTY;
        }
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!eligible(level, recipe, target)) {
                continue;
            }
            var matched = grid(recipe, inputs);
            if (matched.isEmpty()) {
                continue;
            }
            var grid = matched.get();
            if (!recipe.matches(grid, level)
                || recipe.getRemainingItems(grid).stream().anyMatch(stack -> !stack.isEmpty())) {
                continue;
            }
            ItemStack result = recipe.assemble(grid, level.registryAccess());
            if (StackIdentity.same(result, target)) {
                return result;
            }
        }
        return ItemStack.EMPTY;
    }

    // The worker carries only occupied slots. Restore the recipe's holes before vanilla matches it.
    static Optional<CraftingContainer> grid(CraftingRecipe recipe, List<ItemStack> inputs) {
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
        var slots = NonNullList.withSize(9, ItemStack.EMPTY);
        int next = 0;
        var ingredients = recipe.getIngredients();
        for (int index = 0; index < ingredients.size(); index++) {
            Ingredient ingredient = ingredients.get(index);
            if (ingredient.isEmpty()) {
                continue;
            }
            if (next == inputs.size() || !ingredient.test(inputs.get(next))) {
                return Optional.empty();
            }
            slots.set(index / width * 3 + index % width, inputs.get(next++).copyWithCount(1));
        }
        if (next == 0 || next != inputs.size()) {
            return Optional.empty();
        }
        return Optional.of(new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public boolean stillValid(Player player) {
                return false;
            }

            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }
        }, 3, 3, slots));
    }
}
