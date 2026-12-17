package io.github.izakyl.folkways.core.item.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.crafting.CompoundIngredient;
import net.minecraftforge.common.crafting.PartialNBTIngredient;
import net.minecraftforge.common.crafting.StrictNBTIngredient;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraftforge.common.crafting.DifferenceIngredient;
import net.minecraftforge.common.crafting.IntersectionIngredient;

public final class IngredientSpecs {
    private IngredientSpecs() {
    }

    // Display stacks are exhaustive only for simple ingredients, not arbitrary stack predicates.
    public static Optional<ItemSpec> of(Ingredient ingredient) {
        if (ingredient.isEmpty()) {
            return Optional.empty();
        }
        if (ingredient instanceof StrictNBTIngredient) {
            return union(Arrays.stream(ingredient.getItems()).filter(stack -> !stack.isEmpty())
                .map(ItemSpec::exact).toList());
        }
        if (ingredient instanceof PartialNBTIngredient) {
            var json = ingredient.toJson().getAsJsonObject();
            var nbt = net.minecraftforge.common.crafting.CraftingHelper.getNBT(json.get("nbt"));
            return union(Arrays.stream(ingredient.getItems()).filter(stack -> !stack.isEmpty())
                .map(stack -> ItemSpec.of(stack.getItem()).withComponents(nbt)).toList());
        }
        if (ingredient instanceof CompoundIngredient compound) {
            List<ItemSpec> alternatives = new ArrayList<>();
            for (Ingredient child : compound.getChildren()) {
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
        if (ingredient instanceof IntersectionIngredient intersection) {
            var children = intersection.toJson().getAsJsonObject().getAsJsonArray("children");
            Optional<ItemSpec> result = of(Ingredient.fromJson(children.get(0)));
            for (int index = 1; index < children.size(); index++) {
                Optional<ItemSpec> next = of(Ingredient.fromJson(children.get(index)));
                if (result.isEmpty() || next.isEmpty()) {
                    return Optional.empty();
                }
                result = intersect(result.get(), next.get());
            }
            return result;
        }
        if (ingredient instanceof DifferenceIngredient difference) {
            var json = difference.toJson().getAsJsonObject();
            Optional<ItemSpec> base = of(Ingredient.fromJson(json.get("base")));
            Optional<ItemSpec> removed = of(Ingredient.fromJson(json.get("subtracted")));
            return base.isPresent() && removed.isPresent() ? subtract(base.get(), removed.get()) : Optional.empty();
        }
        if (ingredient.isVanilla()) {
            var json = ingredient.toJson();
            var entries = json.isJsonArray() ? json.getAsJsonArray().asList() : List.of(json);
            List<ItemSpec> alternatives = new ArrayList<>();
            for (var entry : entries) {
                var value = entry.getAsJsonObject();
                if (value.has("tag")) {
                    alternatives.add(ItemSpec.of(TagKey.create(Registries.ITEM,
                        new ResourceLocation(value.get("tag").getAsString()))));
                } else if (value.has("item")) {
                    alternatives.add(ItemSpec.of(new ResourceLocation(value.get("item").getAsString())));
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

    private static Optional<ItemSpec> intersect(ItemSpec one, ItemSpec other) {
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

    private static Optional<ItemSpec> subtract(ItemSpec base, ItemSpec removed) {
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

    private static Optional<ItemSpec> union(List<ItemSpec> alternatives) {
        return alternatives.isEmpty() ? Optional.empty() : Optional.of(ItemSpec.anyOf(alternatives));
    }
}
