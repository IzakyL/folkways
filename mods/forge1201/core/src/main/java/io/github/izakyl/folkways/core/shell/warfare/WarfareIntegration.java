package io.github.izakyl.folkways.core.shell.warfare;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class WarfareIntegration {
    private WarfareIntegration() {
    }

    public static void install(IEventBus bus) {
        bus.addListener((Declaring event) -> Vehicles.register(WarfareVehicles.provider()));
        WarfareFacilities.install();
        MinecraftForge.EVENT_BUS.addListener((LevelTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                VehicleCatapults.tick(event.level);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> VehicleCatapults.unload(event.getLevel()));

        MinecraftForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) ->
            WarfareVehicles.left(event.getLevel(), event.getEntity()));

        MinecraftForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) ->
            WarfareExplosions.joined(event.getLevel(), event.getEntity()));
    }
}
