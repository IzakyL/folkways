package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.ChoppingBoardRecipe;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.ponder.Scenes;
import io.github.izakyl.folkways.core.shell.cookery.api.KitchenBindings;
import io.github.izakyl.folkways.vanilla.cookery.farming.CookeryCrops;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.state.BlockState;

public final class KitchenFeatures {
    private KitchenFeatures() {
    }

    static void declare(Declaring event) {
        CookeryCrops.register();
    }

    static void stations() {
        KitchenStations.register(new io.github.izakyl.folkways.vanilla.cookery.stove.StoveStation());
        KitchenStations.register(new io.github.izakyl.folkways.vanilla.cookery.spit.SpitStation());
    }

    static void lessons(Scenes.Scene spit, Scenes.Scene pots, Scenes.Scene equipment) {
        Scenes.add(CookeryContent.ID, spit);
        Scenes.add(CookeryContent.ID, pots);
        Scenes.add(CookeryContent.ID, equipment);
    }

    public static List<ItemStack> outputs(ChoppingBoardRecipe recipe) {
        return List.of(recipe.getResult());
    }

    public static ItemStack current(ChoppingBoardBlockEntity board) {
        return ((KitchenBindings.Board) board).folkways$currentCutStack();
    }

    public static TagKey<Item> shovel() {
        return TagKey.create(Registries.ITEM, PlatformIds.of("kaleidoscope_cookery", "kitchen_shovel"));
    }

    static FoodProperties serving(FoodProperties nativeBite, BlockState state, ItemStack identity) {
        return nativeBite;
    }

    static boolean describe(Recipe<?> source, KitchenMechanics.Details details) {
        if (source instanceof ChoppingBoardRecipe recipe) {
            details.outputs = outputs(recipe);
        }
        return true;
    }
}
