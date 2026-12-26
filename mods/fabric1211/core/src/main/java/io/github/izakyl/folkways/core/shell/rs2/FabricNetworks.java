package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public final class FabricNetworks implements ModInitializer {
    @Override
    public void onInitialize() {
        if (!GameRuntime.isLoaded("refinedstorage")) {
            return;
        }
        Rs2Integration.install();
        PlatformModEvent.listen(Declaring.class, event -> {
            // Snapshot needs GridData's codec, which reads the API set up by Refined Storage's main entrypoint.
            Rs2Bindings.install();
            Rs2Integration.declare(event);
        });
        PlatformModEvent.listen(Registering.class, Rs2NetworkService::register);
        PlatformModEvent.listen(Registering.class, NetworkPanel::register);
        NetworkPanel.install();
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Tally.stopped(server);
            NetworkEvents.stopped(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(NetworkEvents::tick);
    }
}
