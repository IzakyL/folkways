package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.item.api.IngredientSpecs;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.SmithingRecipe;

final class Ingredients {

    private Ingredients() {
    }

    static List<Optional<Ingredient>> grid(CraftingRecipe recipe) {
        return recipe.getIngredients().stream()
            .map(ingredient -> Optional.of(ingredient).filter(slot -> !slot.isEmpty())).toList();
    }

    static List<Optional<Predicate<ItemStack>>> smith(SmithingRecipe recipe) {
        return List.of(Optional.of(recipe::isTemplateIngredient), Optional.of(recipe::isBaseIngredient),
            Optional.of(recipe::isAdditionIngredient));
    }

    static Optional<ItemSpec> specOf(Ingredient ingredient) {
        return IngredientSpecs.of(ingredient);
    }

    static Optional<List<Demand>> demandsOf(List<Ingredient> grid) {
        List<Demand> demands = new ArrayList<>();
        for (Ingredient ingredient : grid) {
            if (ingredient.isEmpty()) {
                continue;
            }
            Optional<ItemSpec> spec = specOf(ingredient);
            if (spec.isEmpty()) {
                return Optional.empty();
            }
            merge(demands, spec.get());
        }
        return demands.isEmpty() ? Optional.empty() : Optional.of(List.copyOf(demands));
    }

    record Demand(ItemSpec spec, long count) {
    }

    private static void merge(List<Demand> demands, ItemSpec spec) {
        for (int index = 0; index < demands.size(); index++) {
            if (demands.get(index).spec().equals(spec)) {
                demands.set(index, new Demand(spec, demands.get(index).count() + 1));
                return;
            }
        }
        demands.add(new Demand(spec, 1));
    }

}
