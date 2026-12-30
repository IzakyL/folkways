package io.github.izakyl.folkways.core.item.api;

import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.intersect;
import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.subtract;
import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.union;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentExactPredicate;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.crafting.CompoundIngredient;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.DifferenceIngredient;
import net.neoforged.neoforge.common.crafting.IntersectionIngredient;

final class NativeIngredients {
    private NativeIngredients() {
    }

    // Display stacks are exhaustive only for simple ingredients, not arbitrary stack predicates.
    static Optional<ItemSpec> of(Ingredient ingredient) {
        if (ingredient.isEmpty()) {
            return Optional.empty();
        }
        var custom = ingredient.getCustomIngredient();
        if (custom instanceof DataComponentIngredient components) {
            if (components.componentsExhaustive()) {
                return union(components.items()
                    .map(item -> new ItemStack(item, 1, components.components()))
                    .filter(components::test)
                    .map(ItemSpec::exact)
                    .toList());
            }
            var patch = components.components().split();
            // A subset spec cannot express a component that must be absent.
            if (!patch.removed().isEmpty()) {
                return Optional.empty();
            }
            var predicate = DataComponentExactPredicate.allOf(patch.added());
            return kinds(components.itemSet())
                .map(spec -> predicate.alwaysMatches() ? spec : spec.withComponents(predicate));
        }
        if (custom instanceof CompoundIngredient compound) {
            List<ItemSpec> alternatives = new ArrayList<>();
            for (Ingredient child : compound.children()) {
                if (child.isEmpty()) {
                    continue;
                }
                Optional<ItemSpec> spec = of(child);
                if (spec.isEmpty()) {
                    return Optional.empty();
                }
                alternatives.add(spec.get());
            }
            return union(alternatives);
        }
        if (custom instanceof IntersectionIngredient intersection) {
            Optional<ItemSpec> result = of(intersection.children().getFirst());
            for (Ingredient child : intersection.children().subList(1, intersection.children().size())) {
                Optional<ItemSpec> next = of(child);
                if (result.isEmpty() || next.isEmpty()) {
                    return Optional.empty();
                }
                result = intersect(result.get(), next.get());
            }
            return result;
        }
        if (custom instanceof DifferenceIngredient difference) {
            Optional<ItemSpec> base = of(difference.base());
            Optional<ItemSpec> removed = of(difference.subtracted());
            return base.isPresent() && removed.isPresent() ? subtract(base.get(), removed.get()) : Optional.empty();
        }
        if (!ingredient.isCustom()) {
            return kinds(ingredient.getValues());
        }
        if (ingredient.isSimple()) {
            return union(ingredient.items().map(item -> ItemSpec.of(item.value())).distinct().toList());
        }
        return Optional.empty();
    }

    private static Optional<ItemSpec> kinds(HolderSet<Item> values) {
        return values.unwrapKey().map(ItemSpec::of)
            .or(() -> union(values.stream().map(item -> ItemSpec.of(item.value())).toList()));
    }
}
