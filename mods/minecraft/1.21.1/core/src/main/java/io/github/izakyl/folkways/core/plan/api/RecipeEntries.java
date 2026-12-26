package io.github.izakyl.folkways.core.plan.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

public final class RecipeEntries {
    private RecipeEntries() {
    }

    public static ResourceLocation id(RecipeHolder<?> entry) {
        return entry.id();
    }

    public static <T extends Recipe<?>> T value(RecipeHolder<T> entry) {
        return entry.value();
    }
}
