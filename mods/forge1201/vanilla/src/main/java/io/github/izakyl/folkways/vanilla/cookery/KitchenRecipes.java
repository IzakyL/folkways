package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.container.StockpotContainer;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexStockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;

public final class KitchenRecipes {
    private KitchenRecipes() {
    }

    public record Entry<R>(ResourceLocation id, R value) {
    }

    public static <I extends Container, R extends Recipe<I>> Stream<Entry<R>> all(
            ServerLevel level, RecipeType<R> type) {
        return level.getRecipeManager().getAllRecipesFor(type).stream()
            .map(KitchenRecipes::entry);
    }

    public static <R extends Recipe<?>> Entry<R> entry(R recipe) {
        return new Entry<>(recipe.getId(), recipe);
    }

    public static Optional<Entry<Recipe<?>>> find(ServerLevel level, ResourceLocation id) {
        return level.getRecipeManager().byKey(id)
            .map(recipe -> new Entry<>(recipe.getId(), recipe));
    }

    public static SimpleContainer input(ItemStack stack) {
        return new SimpleContainer(stack);
    }

    public static SimpleContainer millInput(ItemStack input) {
        return new SimpleContainer(input);
    }

    public static boolean custom(Ingredient ingredient) {
        return !ingredient.isVanilla();
    }

    public record Pan(SimpleContainer input) {
        public static Pan of(List<ItemStack> items) {
            return new Pan(new SimpleContainer(items.toArray(ItemStack[]::new)));
        }
    }

    public record Soup(StockpotContainer input) {
        public static Soup of(StockpotBlockEntity pot) {
            return new Soup(pot.getContainer());
        }
    }

    public static PotRecipe pot(ResourceLocation id, int time, int stirs,
            Ingredient carrier, List<Ingredient> ingredients, ItemStack result) {
        return new PotRecipe(id, time, stirs, carrier, ingredients, result);
    }

    public static StockpotRecipe stockpot(FlexStockpotRecipe flex) {
        return new StockpotRecipe(flex.id(), flex.ingredients(), flex.soupBase(), flex.result(),
            flex.time(), flex.carrier(), flex.visuals());
    }
}
