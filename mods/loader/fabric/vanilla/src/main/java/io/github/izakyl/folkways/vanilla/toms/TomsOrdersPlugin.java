package io.github.izakyl.folkways.vanilla.toms;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class TomsOrdersPlugin implements ModInitializer {
    @Override
    public void onInitialize() {
        PlayChannel.listen(TomsOrderNetwork::register);
        if (ModBootstrap.present("toms_storage")) {
            ServerLifecycleEvents.SERVER_STOPPED.register(server -> TomsOrders.forget());
            if (ModBootstrap.client()) {
                TomsOrdersClient.install();
            }
        }
    }
}
