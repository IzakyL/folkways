package io.github.izakyl.folkways.core.front.engine.colony;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

final class LaborDebugEvents {
    private LaborDebugEvents() {
    }

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(LaborDebugEvents::tick);
        MinecraftForge.EVENT_BUS.addListener(LaborDebug::incident);
        MinecraftForge.EVENT_BUS.addListener(
            (PlayerEvent.PlayerLoggedOutEvent event) -> LaborDebug.forget(event.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            LaborDebug.clear();
        });
    }

    private static void tick(ServerTickEvent event) {
        if (event.phase == ServerTickEvent.Phase.END) {
            LaborDebug.tick(event.getServer());
        }
    }
}
