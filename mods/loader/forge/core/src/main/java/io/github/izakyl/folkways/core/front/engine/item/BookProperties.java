package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.Shape;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

final class BookProperties {
    static final RegistryObject<Item> BOOK = FolkwaysCoreMod.COLONY_BOOK;

    private BookProperties() {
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
