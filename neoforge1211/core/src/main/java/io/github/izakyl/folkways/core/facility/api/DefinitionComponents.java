package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.DefinitionCodec.Field;

final class DefinitionComponents {

    private DefinitionComponents() {
    }

    /** A component map such as {@code {"createbigcannons:power": 4}}, as an item's data components are written. */
    static net.minecraft.core.component.DataComponentMap components(Field field) {
        var json = GSON_TREE.toJsonTree(field.object());
        var ops = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(
            net.minecraft.core.registries.BuiltInRegistries.REGISTRY).createSerializationContext(
            com.mojang.serialization.JsonOps.INSTANCE);
        return net.minecraft.core.component.DataComponentMap.CODEC.parse(ops, json).result()
            .filter(map -> !map.isEmpty()).orElseThrow(field::invalid);
    }

    private static final com.google.gson.Gson GSON_TREE = new com.google.gson.Gson();
}
