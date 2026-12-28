package io.github.izakyl.folkways.core.front.engine.colony;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

final class LaborDebugEvents {
    private LaborDebugEvents() {
    }

    static void install() {
        NeoForge.EVENT_BUS.addListener(LaborDebugEvents::tick);
        NeoForge.EVENT_BUS.addListener(LaborDebug::incident);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
            event -> LaborDebug.forget(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            LaborDebug.clear();
        });
    }

    private static void tick(ServerTickEvent.Post event) {
        LaborDebug.tick(event.getServer());
    }
}
