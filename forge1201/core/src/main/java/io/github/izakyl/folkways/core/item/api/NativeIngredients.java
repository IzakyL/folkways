package io.github.izakyl.folkways.core.item.api;

import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.intersect;
import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.subtract;
import static io.github.izakyl.folkways.core.item.api.IngredientSpecs.union;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.crafting.CompoundIngredient;
import net.minecraftforge.common.crafting.DifferenceIngredient;
import net.minecraftforge.common.crafting.IntersectionIngredient;
import net.minecraftforge.common.crafting.PartialNBTIngredient;
import net.minecraftforge.common.crafting.StrictNBTIngredient;

final class NativeIngredients {
    private NativeIngredients() {
    }

    // Display stacks are exhaustive only for simple ingredients, not arbitrary stack predicates.
    static Optional<ItemSpec> of(Ingredient ingredient) {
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
}
