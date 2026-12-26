package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexPotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexStockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import com.github.ysbbbbbb.kaleidoscopecookery.item.quality.QualityEvaluator;
import com.github.ysbbbbbb.kaleidoscopecookery.item.quality.QualityUtils;
import com.github.ysbbbbbb.kaleidoscopecookery.util.ItemUtils;
import io.github.izakyl.folkways.core.plan.api.RecipeEntries;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;

public final class CookeryRecipes {
    private CookeryRecipes() {
    }

    public record Definition<R>(R recipe, Tag snapshot, boolean flexible) {
    }

    public static <T> T value(Supplier<T> entry) {
        return entry.get();
    }

    public static List<RecipeType<?>> potTypes() {
        return List.of(ModRecipes.POT_RECIPE, ModRecipes.FLEX_POT_RECIPE);
    }

    public static List<RecipeType<?>> stockpotTypes() {
        return List.of(ModRecipes.STOCKPOT_RECIPE, ModRecipes.FLEX_STOCKPOT_RECIPE);
    }

    public static Stream<? extends KitchenRecipes.Entry<?>> pots(ServerLevel level) {
        return Stream.concat(KitchenRecipes.all(level, ModRecipes.POT_RECIPE),
            KitchenRecipes.all(level, ModRecipes.FLEX_POT_RECIPE));
    }

    public static Stream<? extends KitchenRecipes.Entry<?>> stockpots(ServerLevel level) {
        return Stream.concat(KitchenRecipes.all(level, ModRecipes.STOCKPOT_RECIPE),
            KitchenRecipes.all(level, ModRecipes.FLEX_STOCKPOT_RECIPE));
    }

    public static Optional<Definition<PotRecipe>> pot(ServerLevel level, KitchenRecipes.Entry<?> entry) {
        if (entry.value() instanceof PotRecipe fixed) {
            return Optional.of(new Definition<>(fixed, KitchenData.snapshot(level, fixed), false));
        }
        if (entry.value() instanceof FlexPotRecipe flex) {
            var recipe = KitchenRecipes.pot(entry.id(), flex.time(), flex.stirFryCount(),
                flex.carrier(), flex.ingredients(), flex.result());
            return Optional.of(new Definition<>(recipe, KitchenData.snapshot(level, flex), true));
        }
        return Optional.empty();
    }

    public static boolean isStockpot(Object recipe) {
        return recipe instanceof StockpotRecipe || recipe instanceof FlexStockpotRecipe;
    }

    public static Optional<Definition<StockpotRecipe>> stockpot(ServerLevel level, KitchenRecipes.Entry<?> entry) {
        if (entry.value() instanceof StockpotRecipe fixed) {
            return Optional.of(new Definition<>(fixed, KitchenData.snapshot(level, fixed), false));
        }
        if (entry.value() instanceof FlexStockpotRecipe flex) {
            return Optional.of(new Definition<>(KitchenRecipes.stockpot(flex), KitchenData.snapshot(level, flex), true));
        }
        return Optional.empty();
    }

    public static Optional<ResourceLocation> flexiblePot(ServerLevel level, KitchenRecipes.Pan pan) {
        return level.getRecipeManager().getRecipeFor(ModRecipes.FLEX_POT_RECIPE, pan.input(), level)
            .map(holder -> RecipeEntries.id(holder));
    }

    public static Optional<ResourceLocation> flexibleSoup(ServerLevel level, KitchenRecipes.Soup soup) {
        return level.getRecipeManager().getRecipeFor(ModRecipes.FLEX_STOCKPOT_RECIPE, soup.input(), level)
            .map(holder -> RecipeEntries.id(holder));
    }

    public static ItemStack result(ServerLevel level, ItemStack product, List<ItemStack> inputs,
                                   List<Ingredient> ingredients, ResourceLocation id, boolean flexible) {
        var expected = product.copy();
        if (flexible) {
            QualityUtils.setQuality(expected, QualityEvaluator.evaluate(inputs, ingredients, id, level.getSeed()));
        }
        return expected;
    }

    public static boolean acceptsSeeds(ItemStack seeds) {
        return !seeds.is(TagMod.INGREDIENT_BLOCKLIST);
    }

    public static int potSize() {
        return PotRecipe.RECIPES_SIZE;
    }

    public static Ingredient carrier(StockpotRecipe recipe) {
        return recipe.carrier();
    }

    public static Item container(ItemStack stack) {
        return ItemUtils.getContainerItem(stack);
    }
}
