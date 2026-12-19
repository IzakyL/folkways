package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.combat.api.AirportTraffic;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(FolkwaysAirlineMod.ID)
public final class FolkwaysAirlineMod {
    public static final String ID = "folkways_airline";

    public FolkwaysAirlineMod(IEventBus bus, ModContainer container) {
        AirlineContent.register(bus);
        LandingSites.register(AirportLandingSites::sites);
        LandingSites.registerAirports((level, id) -> AirportRegistry.of(level).registered(id));
        AirportTraffic.register(new AirportBookings());
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                AirTraffic.unload(level);
                Airports.unload(level);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> AirTraffic.stop());
        bus.addListener(Registering.class, AirportColony::enroll);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> Airports.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Airports.stopped(event.getServer()));
    }
}
