package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.base.StackIdentity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.item.v1.FabricItemStack;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

public final class Crafting {
    // RecipeManager replaces its by-name map on reload. Keep the index scoped to its current values view.
    private static final Map<RecipeManager, Crafting> TABLES = new WeakHashMap<>();
    private final Collection<RecipeHolder<?>> snapshot;
    private final Map<Item, List<CraftingRecipe>> byOutput = new IdentityHashMap<>();

    private Crafting(RecipeManager manager, HolderLookup.Provider registries) {
        snapshot = manager.getRecipes();
        for (var holder : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            var recipe = holder.value();
            // Subclasses can have input-dependent output and by-products unrelated to their display recipe.
            if ((recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class)
                    || recipe.isSpecial() || !recipe.canCraftInDimensions(3, 3)) {
                continue;
            }
            var result = recipe.getResultItem(registries);
            if (!result.isEmpty()) {
                byOutput.computeIfAbsent(result.getItem(), ignored -> new ArrayList<>()).add(recipe);
            }
        }
    }

    static List<CraftingRecipe> candidates(RecipeManager manager, HolderLookup.Provider registries, ItemStack target) {
        if (target.isEmpty()) return List.of();
        Crafting index = TABLES.get(manager);
        if (index == null || index.snapshot != manager.getRecipes()) {
            index = new Crafting(manager, registries);
            TABLES.put(manager, index);
        }
        return index.byOutput.getOrDefault(target.getItem(), List.of()).stream()
            .filter(recipe -> StackIdentity.same(recipe.getResultItem(registries), target))
            .toList();
    }

    public static List<List<Predicate<ItemStack>>> recipes(ServerLevel level, ItemStack target) {
        List<List<Predicate<ItemStack>>> results = new ArrayList<>();
        for (var recipe : candidates(level.getRecipeManager(), level.registryAccess(), target)) {
            var slots = requirements(recipe);
            if (!slots.isEmpty()) results.add(slots);
        }
        return results;
    }

    static List<Predicate<ItemStack>> requirements(CraftingRecipe recipe) {
        List<Predicate<ItemStack>> slots = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            if (Arrays.stream(ingredient.getItems()).noneMatch(Crafting::consumable)) return List.of();
            slots.add(stack -> consumable(stack) && ingredient.test(stack));
        }
        return slots;
    }

    private static boolean consumable(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem().hasCraftingRemainingItem()) return false;
        // Fabric can also declare a remainder based on this stack's components.
        return !FabricItemStack.class.isInstance(stack) || stack.getRecipeRemainder().isEmpty();
    }

    public static ItemStack assemble(ServerLevel level, List<ItemStack> inputs, ItemStack target) {
        if (inputs.isEmpty() || inputs.size() > 9) return ItemStack.EMPTY;
        for (var recipe : candidates(level.getRecipeManager(), level.registryAccess(), target)) {
            var grid = grid(recipe, inputs);
            if (grid.isEmpty() || !recipe.matches(grid, level)) continue;
            if (recipe.getRemainingItems(grid).stream().anyMatch(stack -> !stack.isEmpty())) continue;
            var result = recipe.assemble(grid, level.registryAccess());
            if (StackIdentity.same(result, target)) return result;
        }
        return ItemStack.EMPTY;
    }

    static CraftingInput grid(CraftingRecipe recipe, List<ItemStack> inputs) {
        // The planner omits blank cells. Restore the shaped recipe's interior gaps before matching.
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
        int height = recipe instanceof ShapedRecipe shaped ? shaped.getHeight() : 3;
        List<ItemStack> cells = new ArrayList<>(width * height);
        int index = 0;
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                cells.add(ItemStack.EMPTY);
                continue;
            }
            if (index == inputs.size()) return CraftingInput.EMPTY;
            ItemStack stack = inputs.get(index++);
            if (!consumable(stack) || !ingredient.test(stack)) return CraftingInput.EMPTY;
            cells.add(stack.copyWithCount(1));
        }
        if (index != inputs.size() || cells.size() > width * height) return CraftingInput.EMPTY;
        while (cells.size() < width * height) cells.add(ItemStack.EMPTY);
        return CraftingInput.of(width, height, cells);
    }
}
