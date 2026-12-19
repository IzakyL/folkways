package io.github.izakyl.folkways.core.shell.warfare;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import net.minecraftforge.eventbus.api.IEventBus;

public final class WarfareIntegration {
    private WarfareIntegration() {
    }

    public static void install(IEventBus bus) {
        bus.addListener((Declaring event) -> Vehicles.register(WarfareVehicles.provider()));
        WarfareVehicles.install();
    }
}
