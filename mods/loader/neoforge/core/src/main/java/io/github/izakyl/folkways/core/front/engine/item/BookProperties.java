package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysDataComponents;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredItem;

final class BookProperties {
    static final DeferredItem<ColonyBookItem> BOOK = FolkwaysItems.COLONY_BOOK;

    private BookProperties() {
    }

    static Shape.Gesture gesture(ItemStack stack) {
        Shape.Gesture written = stack.get(FolkwaysDataComponents.BOOK_GESTURE.get());
        return written == null ? BookGestures.DEFAULT : written;
    }

    static void setGesture(ItemStack stack, Shape.Gesture gesture) {
        stack.set(FolkwaysDataComponents.BOOK_GESTURE.get(), gesture);
    }
}
