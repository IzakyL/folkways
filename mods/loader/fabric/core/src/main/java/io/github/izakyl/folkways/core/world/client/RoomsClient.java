package io.github.izakyl.folkways.core.world.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class RoomsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientRooms.install();
        RoomRendering.install();
        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientRooms.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientRooms.reset());
    }
}
