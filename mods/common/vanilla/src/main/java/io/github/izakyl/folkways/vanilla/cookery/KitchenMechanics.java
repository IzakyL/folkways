package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.soupbase.SoupBaseManager;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.mechanics.api.Mechanics;
import io.github.izakyl.folkways.core.plan.api.RecipeEntries;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;

final class KitchenMechanics {

    private KitchenMechanics() {
    }

    static void declare() {
        for (var station : KitchenStations.all()) {
            BuiltInRegistries.BLOCK.stream().filter(block -> station.matches(block.defaultBlockState()))
                    .forEach(block -> Mechanics.station(Mechanics.Station.block(block,
                            station instanceof io.github.izakyl.folkways.vanilla.cookery.stove.StoveStation
                                    ? CookeryContent.STOVE : CookeryContent.STATION,
                            WaresContent.CRAFTING, station.recipeTypes(), station.conditions())));
        }
        Mechanics.recipes(new Mechanics.Source() {
            public ResourceLocation id() {
                return CookeryContent.ID;
            }

            public List<Mechanics.Processing> recipes(RecipeManager recipes, RegistryAccess registries) {
                List<Mechanics.Processing> result = new ArrayList<>();
                for (var holder : recipes.getRecipes()) {
                    ResourceLocation id = RecipeEntries.id(holder);
                    if (FolkwaysVanillaConfig.refusedRecipes().contains(id)) {
                        continue;
                    }
                    var type = Mechanics.recipeType(RecipeEntries.value(holder).getType());
                    for (var station : Mechanics.stations()) {
                        if (station.delegation().equals(CookeryContent.STATION)
                                && station.recipeTypes().contains(type)) {
                            describe(id, RecipeEntries.value(holder), station.id(), registries)
                                    .ifPresent(result::add);
                        }
                    }
                }
                return List.copyOf(result);
            }
        });
    }

    static final class Details {
        List<Ingredient> ingredients;
        final List<Need> extra = new ArrayList<>();
        final List<Component> conditions = new ArrayList<>();
        List<ItemStack> outputs;
        Ingredient carrier = Ingredient.EMPTY;
        ResourceLocation soup;

        Details(Recipe<?> recipe, RegistryAccess registries) {
            ingredients = new ArrayList<>(recipe.getIngredients());
            outputs = List.of(recipe.getResultItem(registries));
        }
    }

    private static Optional<Mechanics.Processing> describe(ResourceLocation id, Recipe<?> source,
            ResourceLocation station, RegistryAccess registries) {
        Details details = new Details(source, registries);
        if (source instanceof PotRecipe recipe) {
            details.carrier = recipe.carrier();
            details.extra.add(new Need(ItemSpec.of(TagMod.OIL), 1));
        } else if (source instanceof StockpotRecipe recipe) {
            details.carrier = CookeryRecipes.carrier(recipe);
            details.soup = recipe.soupBase();
        } else if (!KitchenFeatures.describe(source, details)) {
            return Optional.empty();
        }
        if (details.soup != null) {
            var base = SoupBaseManager.getSoupBase(details.soup);
            if (base == null) {
                return Optional.empty();
            }
            Optional<ItemSpec> spec = Goods.accepting(base::isSoupBase);
            if (spec.isEmpty()) {
                return Optional.empty();
            }
            details.extra.add(new Need(spec.get(), 1));
        }
        for (Ingredient ingredient : details.ingredients) {
            if (!ingredient.isEmpty()) {
                Optional<ItemSpec> spec = Mechanics.ingredient(ingredient);
                if (spec.isEmpty()) {
                    return Optional.empty();
                }
                details.extra.add(new Need(spec.get(), 1));
            }
        }
        List<Amount> amounts = details.outputs.stream().filter(output -> !output.isEmpty())
                .map(output -> new Amount(Goods.specOf(output), output.getCount())).toList();
        if (amounts.isEmpty() || details.extra.isEmpty()) {
            return Optional.empty();
        }
        if (!details.carrier.isEmpty()) {
            Optional<ItemSpec> spec = Mechanics.ingredient(details.carrier);
            if (spec.isEmpty()) {
                return Optional.empty();
            }
            details.extra.add(new Need(spec.get(), amounts.get(0).count()));
        }
        return Optional.of(new Mechanics.Processing(id, station, details.extra, amounts, details.conditions));
    }
}
