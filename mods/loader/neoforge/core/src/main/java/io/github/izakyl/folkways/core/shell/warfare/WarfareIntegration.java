package io.github.izakyl.folkways.core.shell.warfare;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class WarfareIntegration {
    private WarfareIntegration() {
    }

    public static void install(IEventBus bus) {
        bus.addListener(Declaring.class, event -> Vehicles.register(WarfareVehicles.provider()));
        WarfareVehicles.install();
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Pre event) -> WarfareVehicles.tick(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post event) -> WarfareWeapons.ticked(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post event) -> WarfareMount.turn(event.getEntity()));
    }
}
