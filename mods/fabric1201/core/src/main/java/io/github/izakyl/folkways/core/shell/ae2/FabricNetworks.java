package io.github.izakyl.folkways.core.shell.ae2;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class FabricNetworks implements ModInitializer {
    @Override
    public void onInitialize() {
        if (!GameRuntime.isLoaded("ae2")) {
            return;
        }
        Ae2Integration.install();
        PlatformModEvent.listen(Declaring.class, Ae2Integration::declare);
        PlatformModEvent.listen(Registering.class, Ae2NetworkService::register);
        PlatformModEvent.listen(Registering.class, NetworkPanel::register);
        NetworkPanel.install();
        Ae2Bindings.install();
        ServerLifecycleEvents.SERVER_STOPPING.register(Tally::stopped);
    }
}
