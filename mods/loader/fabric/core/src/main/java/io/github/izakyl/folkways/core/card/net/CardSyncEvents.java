package io.github.izakyl.folkways.core.card.net;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class CardSyncEvents {
    private CardSyncEvents() {
    }

    public static void install() {
        ServerTickEvents.END_SERVER_TICK.register(CardSync::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((connection, server) -> CardSync.forget(connection.player));
    }
}
