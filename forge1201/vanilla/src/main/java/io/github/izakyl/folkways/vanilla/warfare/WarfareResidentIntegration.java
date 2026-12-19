package io.github.izakyl.folkways.vanilla.warfare;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.warfare.WarfareAirfields;
import io.github.izakyl.folkways.core.shell.warfare.WarfareVehicles;
import io.github.izakyl.folkways.core.shell.warfare.WarfareWeapons;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.common.MinecraftForge;

public final class WarfareResidentIntegration {
    private WarfareResidentIntegration() {
    }

    public static void install(IEventBus bus) {
        if (FMLEnvironment.dist.isClient()) {
            WarfareClient.install();
        }
        WarfareVehicles.gameplay(new WarfareCrew());
        WarfareAirfields.install(new VehicleAirports());
        bus.addListener((Declaring event) -> WarfareWeapons.register(WarfareRoster.ALL));
        bus.addListener(WarfareCrew::declare);
        bus.addListener(WarfareStations::declare);
        bus.addListener(WarfareStations::enroll);
        MinecraftForge.EVENT_BUS.addListener(WarfareStations::left);
    }
}
