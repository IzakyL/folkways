package io.github.izakyl.folkways.vanilla.cookery;

import static io.github.izakyl.folkways.vanilla.cookery.CookeryScenes.item;

import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.BambooTrayRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.ChoppingBoardRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexPotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexStockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.MillstoneRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.TeapotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import com.github.ysbbbbbb.kaleidoscopecookery.item.quality.Quality;
import com.github.ysbbbbbb.kaleidoscopecookery.item.quality.QualityUtils;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.ponder.Scenes;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.vanilla.cookery.farming.CookeryCrops;
import io.github.izakyl.folkways.vanilla.cookery.farming.CookerySickle;
import io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneDrive;
import io.github.izakyl.folkways.vanilla.cookery.tavern.TavernSupport;
import io.github.izakyl.folkways.vanilla.cookery.teapot.TeapotStation;
import io.github.izakyl.folkways.vanilla.cookery.tray.TrayStation;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.state.BlockState;

public final class KitchenFeatures {
    private KitchenFeatures() {
    }

    static void declare(Declaring event) {
        CookeryCrops.register();
        CookerySickle.register();
        event.urges(CookeryContent.ID, MillstoneDrive::urges);
    }

    static void stations() {
        KitchenStations.register(new TrayStation());
        KitchenStations.register(new TeapotStation());
        KitchenStations.register(new io.github.izakyl.folkways.vanilla.cookery.stove.StoveStation());
        KitchenStations.register(new io.github.izakyl.folkways.vanilla.cookery.spit.SpitStation());
        KitchenStations.register(new io.github.izakyl.folkways.vanilla.cookery.steamer.SteamerStation());
        KitchenStations.register(new io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneStation());
        if (OptionalIntegrations.TAVERN.enabled()) {
            TavernSupport.register();
        }
    }

    static void lessons(Scenes.Scene spit, Scenes.Scene pots, Scenes.Scene equipment) {
        Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "cookery_millstone", io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneScene::program,
                item("millstone")));
        Scenes.add(CookeryContent.ID, spit);
        Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "cookery_steamer", io.github.izakyl.folkways.vanilla.cookery.steamer.SteamerScene::program,
                item("steamer")));
        Scenes.add(CookeryContent.ID, pots);
        Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "cookery_rice", io.github.izakyl.folkways.vanilla.cookery.farming.RiceScene::program,
                item("rice"), item("wild_rice"), item("rice_panicle")));
        Scenes.add(CookeryContent.ID, equipment);
        Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "cookery_tray", io.github.izakyl.folkways.vanilla.cookery.tray.TrayScene::program, item("bamboo_tray")));
        Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "cookery_teapot", io.github.izakyl.folkways.vanilla.cookery.teapot.TeaScene::program, item("teapot"), item("empty_cup")));
        Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "cookery_chain", io.github.izakyl.folkways.vanilla.cookery.pot.CookingChainScene::program,
                item("flour"), item("raw_dough"), item("raw_noodles")));
        if (OptionalIntegrations.TAVERN.enabled()) {
            Scenes.add(CookeryContent.ID, Scenes.scene("folkways_vanilla", "tavern",
                io.github.izakyl.folkways.vanilla.cookery.tavern.TavernScene::program,
                PlatformIds.of("kaleidoscope_tavern", "barrel")));
        }
    }

    public static List<ItemStack> outputs(ChoppingBoardRecipe recipe) {
        return recipe.getResults();
    }

    public static ItemStack current(ChoppingBoardBlockEntity board) {
        return board.getCurrentCutStack();
    }

    public static TagKey<Item> shovel() {
        return TagMod.KITCHEN_SHOVEL;
    }

    static FoodProperties serving(FoodProperties nativeBite, BlockState state, ItemStack identity) {
        int quality = state.getValue(FoodBiteBlock.QUALITY);
        double ratio = 1.0D;
        if (quality != FoodBiteBlock.DEFAULT_QUALITY) {
            Quality actual = Quality.BY_ID.apply(quality);
            QualityUtils.setQuality(identity, actual);
            ratio = actual.getRatio();
        }
        return KitchenTools.serving(nativeBite, ratio);
    }

    static boolean describe(Recipe<?> source, KitchenMechanics.Details details) {
        if (source instanceof FlexPotRecipe recipe) {
            details.carrier = recipe.carrier();
            details.extra.add(new Need(ItemSpec.of(TagMod.OIL), 1));
        } else if (source instanceof FlexStockpotRecipe recipe) {
            details.carrier = recipe.carrier();
            details.soup = recipe.soupBase();
        } else if (source instanceof ChoppingBoardRecipe recipe) {
            details.outputs = outputs(recipe);
        } else if (source instanceof MillstoneRecipe recipe) {
            details.outputs = recipe.results().stream().filter(output -> output.chance() >= 1)
                    .map(output -> output.stack()).toList();
            details.conditions.add(Component.translatable("folkways.mechanics.byproducts"));
        } else if (source instanceof TeapotRecipe recipe) {
            if (recipe.ingredientCount() != 1) {
                return false;
            }
            details.ingredients = List.of(recipe.ingredient());
            var bucket = BuiltInRegistries.FLUID.get(recipe.teaFluid()).getBucket();
            if (bucket == Items.AIR) {
                return false;
            }
            details.extra.add(new Need(Goods.specOf(bucket.getDefaultInstance()), 1));
            details.outputs = List.of(recipe.result().copyWithCount(TeapotRecipe.OUTPUT_COUNT));
        } else if (source instanceof BambooTrayRecipe recipe) {
            details.conditions.add(Component.translatable(
                    recipe.getSubtype() == BambooTrayRecipe.Subtype.WETTING
                            ? "folkways.mechanics.wetting" : "folkways.mechanics.drying"));
        }
        return true;
    }
}
