package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.front.api.Shape;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class BookProperties {
    private BookProperties() {
    }

    static void register(ResourceKey<Item> key, Item book) {
        Registry.register(BuiltInRegistries.ITEM, key, book);
    }

    static Shape.Gesture gesture(ItemStack stack) {
        if (stack.hasTag()) {
            String name = stack.getTag().getString("folkways_core:gesture");
            for (Shape.Gesture gesture : Shape.Gesture.values()) {
                if (gesture.getSerializedName().equals(name)) {
                    return gesture;
                }
            }
        }
        return BookGestures.DEFAULT;
    }

    static void setGesture(ItemStack stack, Shape.Gesture gesture) {
        stack.getOrCreateTag().putString("folkways_core:gesture", gesture.getSerializedName());
    }
}
