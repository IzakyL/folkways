package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class CardSyncEvents {
    private CardSyncEvents() {
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        CardSync.tick(event.getServer());
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CardSync.forget(event.getEntity());
    }
}
