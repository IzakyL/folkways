package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.combat.api.AirportTraffic;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(FolkwaysAirlineMod.ID)
public final class FolkwaysAirlineMod {
    public static final String ID = "folkways_airline";

    public FolkwaysAirlineMod(FMLJavaModLoadingContext context) {
        IEventBus bus = context.getModEventBus();
        AirlineContent.register(bus);
        LandingSites.register(AirportLandingSites::sites);
        LandingSites.registerAirports((level, id) -> AirportRegistry.of(level).registered(id));
        AirportTraffic.register(new AirportBookings());
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                AirTraffic.unload(level);
                Airports.unload(level);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> AirTraffic.stop());
        bus.addListener(AirportColony::enroll);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                Airports.tick(event.getServer());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Airports.stopped(event.getServer()));
    }
}
