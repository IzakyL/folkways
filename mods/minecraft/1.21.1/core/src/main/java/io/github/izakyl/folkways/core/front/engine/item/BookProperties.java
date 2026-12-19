package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.upgrade.ComponentCodecs;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class BookProperties {
    public static final DataComponentType<Shape.Gesture> GESTURE = DataComponentType.<Shape.Gesture>builder()
        .persistent(ComponentCodecs.bookGesture(BookGestures.CODEC))
        .networkSynchronized(BookGestures.STREAM_CODEC)
        .build();

    private BookProperties() {
    }

    static void register(ResourceKey<Item> key, Item book) {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PlatformIds.of(FolkwaysCoreMod.MOD_ID, "book_gesture"), GESTURE);
        Registry.register(BuiltInRegistries.ITEM, key, book);
    }

    static Shape.Gesture gesture(ItemStack stack) {
        Shape.Gesture written = stack.get(GESTURE);
        return written == null ? BookGestures.DEFAULT : written;
    }

    static void setGesture(ItemStack stack, Shape.Gesture gesture) {
        stack.set(GESTURE, gesture);
    }
}
