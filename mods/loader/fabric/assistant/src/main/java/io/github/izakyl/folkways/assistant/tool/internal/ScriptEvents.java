package io.github.izakyl.folkways.assistant.tool.internal;

import io.github.izakyl.folkways.assistant.net.ToolNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class ScriptEvents {
    private ScriptEvents() {
    }

    public static void install() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ScriptHost.logout(handler.player);
            ToolNetwork.disconnect(handler.player);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ScriptHost.stopping());
    }
}
