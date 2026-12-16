package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.talk.TalkMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = TalkMod.ID, value = Dist.CLIENT)
public final class TalkEvents {

    private TalkEvents() {
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        TalkClient.disconnect();
    }
}
