package io.github.izakyl.folkways.core.front.engine.registry;

import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.BookGestures;
import io.github.izakyl.folkways.core.upgrade.ComponentCodecs;
import net.minecraft.core.component.DataComponentType;

public final class FolkwaysDataComponents {
    public static final DataComponentType<Shape.Gesture> BOOK_GESTURE = DataComponentType.<Shape.Gesture>builder()
        .persistent(ComponentCodecs.bookGesture(BookGestures.CODEC))
        .networkSynchronized(BookGestures.STREAM_CODEC)
        .build();

    private FolkwaysDataComponents() {
    }
}
