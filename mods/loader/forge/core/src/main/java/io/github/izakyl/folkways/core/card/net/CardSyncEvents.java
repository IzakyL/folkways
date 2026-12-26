package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class CardSyncEvents {
    private CardSyncEvents() {
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        CardSync.tick(event.getServer());
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CardSync.forget(event.getEntity());
    }
}
