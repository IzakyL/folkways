package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.person.Supplies.Slot;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.crafting.IShapedRecipe;

final class Assembly {
    private final List<? extends Predicate<ItemStack>> ingredients;
    private final List<Slot> stock;
    private final Slot[] picks;

    private Assembly(List<? extends Predicate<ItemStack>> ingredients, List<Slot> stock) {
        this.ingredients = ingredients;
        this.stock = stock;
        this.picks = new Slot[ingredients.size()];
    }

    // Reassign an earlier, more permissive ingredient when a later one needs its last item.
    private boolean pick(int index, Set<Slot> tried) {
        for (Slot slot : stock) {
            if (!ingredients.get(index).test(slot.stack()) || !tried.add(slot)) {
                continue;
            }
            int remaining = slot.stack().getCount();
            for (Slot used : picks) {
                if (used == slot) {
                    remaining--;
                }
            }
            if (remaining > 0) {
                picks[index] = slot;
                return true;
            }
            for (int i = 0; i < picks.length; i++) {
                if (picks[i] == slot && pick(i, tried)) {
                    picks[index] = slot;
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    static Runnable craft(ServerLevel level, BlockPos pos, ResidentEntity worker, Supplies supplies, ItemStack target) {
        var refused = FolkwaysVanillaConfig.refusedRecipes();
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (refused.contains(recipe.getId()) || recipe.isSpecial() || !recipe.canCraftInDimensions(3, 3)
                    || !recipe.getResultItem(level.registryAccess()).is(target.getItem())) {
                continue;
            }
            var ingredients = recipe.getIngredients();
            if (ingredients.isEmpty() || ingredients.size() > 9 || ingredients.stream().allMatch(Ingredient::isEmpty)) {
                continue;
            }
            var batch = new Assembly(ingredients, supplies.slots);
            int width = recipe instanceof IShapedRecipe<?> shaped ? shaped.getRecipeWidth() : 3;
            var grid = batch.grid(width);
            if (grid == null || !recipe.matches(grid, level)) {
                continue;
            }
            var result = recipe.assemble(grid, level.registryAccess());
            if (ItemStack.isSameItemSameTags(result, target)) {
                return () -> batch.commit(level, pos, worker, supplies, result, recipe.getRemainingItems(grid));
            }
        }
        return null;
    }

    private void commit(ServerLevel level, BlockPos pos, ResidentEntity worker, Supplies supplies,
            ItemStack result, List<ItemStack> extras) {
        for (Slot slot : picks) {
            if (slot != null) {
                slot.take();
            }
        }
        worker.setItemInHand(InteractionHand.MAIN_HAND, result);
        extras.forEach(stack -> supplies.returnItem(level, pos, stack));
    }

    private boolean fill(Container input, int width, int stride) {
        for (int i = 0; i < picks.length; i++) {
            if (ingredients.get(i) instanceof Ingredient ingredient && ingredient.isEmpty()) {
                continue;
            }
            if (!pick(i, new HashSet<>())) {
                return false;
            }
        }
        for (int i = 0; i < picks.length; i++) {
            if (picks[i] != null) {
                input.setItem(i / width * stride + i % width, picks[i].stack().copyWithCount(1));
            }
        }
        return true;
    }

    @Nullable
    private TransientCraftingContainer grid(int width) {
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public boolean stillValid(Player player) {
                return false;
            }

            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }
        }, 3, 3);
        return width > 0 && width <= 3 && picks.length <= width * 3 && fill(grid, width, 3) ? grid : null;
    }

    @Nullable
    static Runnable cut(ServerLevel level, ResidentEntity worker, Supplies supplies, ItemStack target) {
        var refused = FolkwaysVanillaConfig.refusedRecipes();
        for (Slot slot : supplies.slots) {
            var input = new SimpleContainer(slot.stack().copyWithCount(1));
            for (var recipe : level.getRecipeManager().getRecipesFor(RecipeType.STONECUTTING, input, level)) {
                if (refused.contains(recipe.getId())) {
                    continue;
                }
                var result = recipe.assemble(input, level.registryAccess());
                if (ItemStack.isSameItemSameTags(result, target)) {
                    return () -> {
                        slot.take();
                        worker.setItemInHand(InteractionHand.MAIN_HAND, result);
                    };
                }
            }
        }
        return null;
    }

    @Nullable
    static Runnable smith(ServerLevel level, BlockPos pos, ResidentEntity worker, Supplies supplies, ItemStack target) {
        var refused = FolkwaysVanillaConfig.refusedRecipes();
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.SMITHING)) {
            if (refused.contains(recipe.getId())) {
                continue;
            }
            var batch = new Assembly(List.<Predicate<ItemStack>>of(recipe::isTemplateIngredient,
                recipe::isBaseIngredient, recipe::isAdditionIngredient), supplies.slots);
            var grid = new SimpleContainer(3);
            if (!batch.fill(grid, 3, 3) || !recipe.matches(grid, level)) {
                continue;
            }
            var result = recipe.assemble(grid, level.registryAccess());
            if (ItemStack.isSameItemSameTags(result, target)) {
                return () -> batch.commit(level, pos, worker, supplies, result, recipe.getRemainingItems(grid));
            }
        }
        return null;
    }
}
