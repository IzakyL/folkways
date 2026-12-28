package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;

public final class ItemChoice {

    @FunctionalInterface
    public interface Opener {

        void open(Screen parent, Consumer<Optional<ItemFilter>> chosen);
    }

    private static Opener held = (parent, chosen) -> {
    };

    private ItemChoice() {
    }

    public static void install(Opener opener) {
        held = opener;
    }

    public static void open(Screen parent, Consumer<Optional<ItemFilter>> chosen) {
        held.open(parent, chosen);
    }
}
