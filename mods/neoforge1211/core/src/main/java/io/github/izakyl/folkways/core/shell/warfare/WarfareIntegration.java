package io.github.izakyl.folkways.core.shell.warfare;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class WarfareIntegration {
    private WarfareIntegration() {
    }

    public static void install(IEventBus bus) {
        bus.addListener(Declaring.class, event -> Vehicles.register(WarfareVehicles.provider()));
        WarfareFacilities.install();
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> VehicleCatapults.tick(event.getLevel()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> VehicleCatapults.unload(event.getLevel()));
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Pre event) -> WarfareVehicles.tick(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) ->
            WarfareVehicles.left(event.getLevel(), event.getEntity()));
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post event) -> WarfareWeapons.ticked(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) ->
            WarfareExplosions.joined(event.getLevel(), event.getEntity()));
    }
}
