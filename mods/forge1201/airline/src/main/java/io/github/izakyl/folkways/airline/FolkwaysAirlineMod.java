package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.combat.api.AirportTraffic;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.MinecraftForge;

@Mod(FolkwaysAirlineMod.ID)
public final class FolkwaysAirlineMod {
    public static final String ID = "folkways_airline";

    public FolkwaysAirlineMod(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context) { IEventBus bus = context.getModEventBus();
        AirlineContent.register(bus);
        LandingSites.register(AirportLandingSites::sites);
        LandingSites.registerAirports((level, id) -> AirportRegistry.of(level).registered(id));
        AirportTraffic.register(new AirportBookings());
        MinecraftForge.EVENT_BUS.addListener(AirTraffic::unload);
        MinecraftForge.EVENT_BUS.addListener(Airports::unload);
        MinecraftForge.EVENT_BUS.addListener(AirTraffic::stop);
        bus.addListener(AirportColony::enroll);
        MinecraftForge.EVENT_BUS.addListener(Airports::tick);
        MinecraftForge.EVENT_BUS.addListener(Airports::stopped);
    }
}
