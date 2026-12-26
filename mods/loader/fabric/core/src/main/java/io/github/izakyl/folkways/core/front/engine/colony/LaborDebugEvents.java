package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.work.internal.LaborIncident;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

final class LaborDebugEvents {
    private LaborDebugEvents() {
    }

    static void install() {
        ServerTickEvents.END_SERVER_TICK.register(LaborDebug::tick);
        PlatformEvent.listen(LaborIncident.class, LaborDebug::incident);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LaborDebug.forget(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> LaborDebug.clear());
    }
}
