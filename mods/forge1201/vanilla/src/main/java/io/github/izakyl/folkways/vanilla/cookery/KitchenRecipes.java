package io.github.izakyl.folkways.vanilla.cookery;

import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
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

    public static void wear(ServerLevel level, Mob user, ItemStack tool) {
        tool.hurtAndBreak(1, user, ignored -> { });
    }
}
