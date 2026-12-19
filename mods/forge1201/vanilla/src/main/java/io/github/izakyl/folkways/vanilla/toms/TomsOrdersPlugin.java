package io.github.izakyl.folkways.vanilla.toms;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;

// Ordering from the colony at a Tom's Simple Storage terminal. The payloads register whatever is installed, so a
// client and server always agree on them; the button and requests only exist with Tom's Simple Storage.
public final class TomsOrdersPlugin {

    private TomsOrdersPlugin() {
    }

    public static void install(IEventBus modBus) {
        PlayChannel.listen(modBus, TomsOrderNetwork::register);
        if (!ModList.get().isLoaded("toms_storage")) {
            return;
        }
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> TomsOrders.forget());
        if (FMLEnvironment.dist.isClient()) {
            TomsOrdersClient.install();
        }
    }
}
