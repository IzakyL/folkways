package io.github.izakyl.folkways.core.front.engine.registry;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.upgrade.RegistryAliases;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.BookGestures;
import io.github.izakyl.folkways.core.upgrade.ComponentCodecs;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FolkwaysDataComponents {
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(
        BuiltInRegistries.DATA_COMPONENT_TYPE,
        FolkwaysCoreMod.MOD_ID
    );

    /** What a book does with a click: take things in, mark out a box or draw a line. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Shape.Gesture>> BOOK_GESTURE =
        COMPONENTS.register(
            "book_gesture",
            () -> DataComponentType.<Shape.Gesture>builder()
                .persistent(ComponentCodecs.bookGesture(BookGestures.CODEC))
                .networkSynchronized(BookGestures.STREAM_CODEC)
                .build()
        );

    private FolkwaysDataComponents() {
    }

    public static void register(IEventBus modBus) {
        RegistryAliases.register(COMPONENTS, modBus);
    }
}
