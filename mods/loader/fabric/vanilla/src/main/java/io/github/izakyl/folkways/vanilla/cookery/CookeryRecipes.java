package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.datagen.tag.TagItem;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;

/** Fabric Cookery 1.0.1 has fixed recipes only and serves stockpot portions in bowls. */
public final class CookeryRecipes {
    private CookeryRecipes() {
    }

    public record Definition<R>(R recipe, Tag snapshot, boolean flexible) {
    }

    public static <T> T value(T entry) {
        return entry;
    }

    public static List<RecipeType<?>> potTypes() {
        return List.of(ModRecipes.POT_RECIPE);
    }

    public static List<RecipeType<?>> stockpotTypes() {
        return List.of(ModRecipes.STOCKPOT_RECIPE);
    }

    public static Stream<? extends KitchenRecipes.Entry<?>> pots(ServerLevel level) {
        return KitchenRecipes.all(level, ModRecipes.POT_RECIPE);
    }

    public static Stream<? extends KitchenRecipes.Entry<?>> stockpots(ServerLevel level) {
        return KitchenRecipes.all(level, ModRecipes.STOCKPOT_RECIPE);
    }

    public static Optional<Definition<PotRecipe>> pot(ServerLevel level, KitchenRecipes.Entry<?> entry) {
        if (entry.value() instanceof PotRecipe fixed) {
            return Optional.of(new Definition<>(fixed, KitchenData.snapshot(level, fixed), false));
        }
        return Optional.empty();
    }

    public static boolean isStockpot(Object recipe) {
        return recipe instanceof StockpotRecipe;
    }

    public static Optional<Definition<StockpotRecipe>> stockpot(ServerLevel level, KitchenRecipes.Entry<?> entry) {
        if (entry.value() instanceof StockpotRecipe fixed) {
            return Optional.of(new Definition<>(fixed, KitchenData.snapshot(level, fixed), false));
        }
        return Optional.empty();
    }

    public static Optional<ResourceLocation> flexiblePot(ServerLevel level, KitchenRecipes.Pan pan) {
        return Optional.empty();
    }

    public static Optional<ResourceLocation> flexibleSoup(ServerLevel level, KitchenRecipes.Soup soup) {
        return Optional.empty();
    }

    public static ItemStack result(ServerLevel level, ItemStack product, List<ItemStack> inputs,
                                   List<Ingredient> ingredients, ResourceLocation id, boolean flexible) {
        return product.copy();
    }

    public static boolean acceptsSeeds(ItemStack seeds) {
        return seeds.is(TagItem.POT_INGREDIENT);
    }

    public static int potSize() {
        return 9;
    }

    public static Ingredient carrier(StockpotRecipe recipe) {
        return Ingredient.of(Items.BOWL);
    }

    public static Item container(ItemStack stack) {
        // Native addIngredient consumes the stack without returning a container.
        return Items.AIR;
    }
}
