package io.github.izakyl.folkways.core.item.api;

import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.intersect;
import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.subtract;
import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.union;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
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
            if (components.items().size() == 0) {
                return Optional.empty();
            }
            if (components.isStrict()) {
                return union(
                    Arrays.stream(ingredient.getItems())
                    .filter(stack -> !stack.isEmpty())
                    .map(ItemSpec::exact)
                    .toList());
            }
            ItemSpec kinds =
                components
                .items()
                .unwrapKey()
                .map(ItemSpec::of)
                .orElseGet(
                () ->
                    ItemSpec.anyOf(
                        components.items().stream()
                        .map(holder -> ItemSpec.of(holder.value()))
                        .toList()));
            return Optional.of(
                components.components().alwaysMatches() ? kinds : kinds.withComponents(components.components()));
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
        if (ingredient.hasNoItems()) {
            return Optional.empty();
        }
        if (!ingredient.isCustom()) {
            List<ItemSpec> alternatives = new ArrayList<>();
            for (Ingredient.Value value : ingredient.getValues()) {
                if (value instanceof Ingredient.TagValue tag) {
                    alternatives.add(ItemSpec.of(tag.tag()));
                } else if (value instanceof Ingredient.ItemValue item && !item.item().isEmpty()) {
                    alternatives.add(ItemSpec.of(item.item().getItem()));
                } else {
                    return Optional.empty();
                }
            }
            return union(alternatives);
        }
        if (ingredient.isSimple()) {
            return union(
                Arrays.stream(ingredient.getItems())
                .filter(stack -> !stack.isEmpty())
                .map(stack -> ItemSpec.of(stack.getItem()))
                .distinct()
                .toList());
        }
        return Optional.empty();
    }
}
