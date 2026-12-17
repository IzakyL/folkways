package io.github.izakyl.folkways.core.item.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

public final class IngredientSpecs {
    private IngredientSpecs() {
    }

    public static Optional<ItemSpec> of(Ingredient ingredient) {
        return NativeIngredients.of(ingredient);
    }

    /** One item per alternative, preserving the recipe's component constraints for stack-based machines. */
    public static List<ItemSpec> choices(Ingredient ingredient) {
        return of(ingredient).stream()
            .flatMap(spec -> alternatives(spec).stream())
            .flatMap(spec -> Goods.members(spec).stream().map(item -> item(item, spec.components())))
            .distinct()
            .toList();
    }

    private static List<ItemSpec> alternatives(ItemSpec spec) {
        return spec.anyOf().isEmpty() ? List.of(spec) : List.copyOf(spec.anyOf());
    }

    private static ItemSpec item(Item item, Optional<ItemComponents> components) {
        return new ItemSpec(Optional.of(BuiltInRegistries.ITEM.getKey(item)), Optional.empty(), Set.of(), components);
    }

    static Optional<ItemSpec> intersect(ItemSpec one, ItemSpec other) {
        List<ItemSpec> result = new ArrayList<>();
        for (ItemSpec first : alternatives(one)) {
            for (ItemSpec second : alternatives(other)) {
                Optional<ItemComponents> components =
                    first.components().isEmpty() ? second.components() : first.components();
                if (first.components().isPresent() && second.components().isPresent()) {
                    components = first.components().get().intersect(second.components().get());
                    if (components.isEmpty()) {
                        continue;
                    }
                }
                for (Item item : Goods.members(first)) {
                    if (Goods.members(second).contains(item)) {
                        result.add(item(item, components));
                    }
                }
            }
        }
        return union(result);
    }

    static Optional<ItemSpec> subtract(ItemSpec base, ItemSpec removed) {
        List<ItemSpec> result = new ArrayList<>();
        for (ItemSpec alternative : alternatives(base)) {
            for (Item item : Goods.members(alternative)) {
                ItemSpec candidate = item(item, alternative.components());
                if (Goods.includes(removed, candidate)) {
                    continue;
                }
                // A complement of component values cannot be expressed by a positive component
                // constraint.
                if (Goods.overlap(removed, candidate)) {
                    return Optional.empty();
                }
                result.add(candidate);
            }
        }
        return union(result);
    }

    static Optional<ItemSpec> union(List<ItemSpec> alternatives) {
        return alternatives.isEmpty() ? Optional.empty() : Optional.of(ItemSpec.anyOf(alternatives));
    }
}
