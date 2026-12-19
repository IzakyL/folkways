package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.talk.TalkMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = TalkMod.ID, value = Dist.CLIENT)
public final class TalkEvents {

    private TalkEvents() {
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        TalkClient.disconnect();
    }
}
