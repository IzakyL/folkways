package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;

public final class FolkwaysAirlineMod implements ModInitializer {
    public static final String ID = "folkways_airline";

    @Override
    public void onInitialize() {
        AirlineContent.register();
        TowerLifecycle.register();
        AirportLandingSites.register();
        PlatformModEvent.listen(Registering.class, AirportColony::enroll);
        ServerWorldEvents.UNLOAD.register((server, level) -> {
            AirTraffic.unload(level);
            Airports.unload(level);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> AirTraffic.stop());
        ServerTickEvents.END_SERVER_TICK.register(Airports::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(Airports::stopped);
    }
}
