package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.container.SimpleInput;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.container.StockpotInput;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexStockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

public final class KitchenRecipes {
    private KitchenRecipes() {
    }

    public record Entry<R>(ResourceLocation id, R value) {
    }

    public static <I extends RecipeInput, R extends Recipe<I>> Stream<Entry<R>> all(
            ServerLevel level, RecipeType<R> type) {
        return level.getRecipeManager().getAllRecipesFor(type).stream()
            .map(KitchenRecipes::entry);
    }

    public static <R extends Recipe<?>> Entry<R> entry(RecipeHolder<R> recipe) {
        return new Entry<>(recipe.id(), recipe.value());
    }

    public static Optional<Entry<Recipe<?>>> find(ServerLevel level, ResourceLocation id) {
        return level.getRecipeManager().byKey(id)
            .map(recipe -> new Entry<>(recipe.id(), recipe.value()));
    }

    public static SingleRecipeInput input(ItemStack stack) {
        return new SingleRecipeInput(stack);
    }

    public static SimpleInput millInput(ItemStack input) {
        return new SimpleInput(List.of(input));
    }

    public static boolean custom(Ingredient ingredient) {
        return ingredient.isCustom();
    }

    public record Pan(SimpleInput input) {
        public static Pan of(List<ItemStack> items) {
            return new Pan(new SimpleInput(items));
        }
    }

    public record Soup(StockpotInput input) {
        public static Soup of(StockpotBlockEntity pot) {
            return new Soup(pot.getInput());
        }
    }

    public static PotRecipe pot(ResourceLocation id, int time, int stirs,
            Ingredient carrier, List<Ingredient> ingredients, ItemStack result) {
        return new PotRecipe(time, stirs, carrier, ingredients, result);
    }

    public static StockpotRecipe stockpot(FlexStockpotRecipe flex) {
        return new StockpotRecipe(flex.ingredients(), flex.soupBase(), flex.result(),
            flex.time(), flex.carrier(), flex.visuals());
    }
}
