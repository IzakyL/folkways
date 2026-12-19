package io.github.izakyl.folkways.core.item.api;

import java.util.Arrays;
import java.util.Optional;
import net.minecraft.world.item.crafting.Ingredient;

final class NativeIngredients {
    private NativeIngredients() {
    }

    static Optional<ItemSpec> of(Ingredient ingredient) {
        // Fabric only guarantees an exhaustive item list for non-testing ingredients.
        if (ingredient.isEmpty() || ingredient.requiresTesting()) {
            return Optional.empty();
        }
        return IngredientSpecs.union(Arrays.stream(ingredient.getItems())
            .filter(stack -> !stack.isEmpty())
            .map(stack -> ItemSpec.of(stack.getItem()))
            .distinct()
            .toList());
    }
}
