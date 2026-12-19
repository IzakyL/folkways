package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.core.front.client.WorldText;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class TalkSetup implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TalkClient.setup();
        WorldText.register(TalkClient::render);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TalkClient.disconnect());
    }
}
