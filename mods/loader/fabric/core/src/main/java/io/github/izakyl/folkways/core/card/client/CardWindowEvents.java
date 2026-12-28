package io.github.izakyl.folkways.core.card.client;

import net.fabricmc.api.ClientModInitializer;

public final class CardWindowEvents implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CardWindow.install();
    }
}
