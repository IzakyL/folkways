package io.github.izakyl.folkways.core.plan.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;

public final class RecipeEntries {
    private RecipeEntries() {
    }

    public static ResourceLocation id(Recipe<?> entry) {
        return entry.getId();
    }

    public static <T extends Recipe<?>> T value(T entry) {
        return entry;
    }
}
