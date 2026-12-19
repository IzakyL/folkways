package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.container.SimpleInput;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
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

    public static void wear(ServerLevel level, Mob user, ItemStack tool) {
        tool.hurtAndBreak(1, level, user, ignored -> { });
    }
}
