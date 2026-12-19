package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class PasturePlugin {

    private PasturePlugin() {
    }

    public static void install(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((BabyEntitySpawnEvent event) ->
            BreedingPerks.born(event.getParentA(), event.getParentB(), event.getChild()));
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post event) -> BreedingPerks.cooldown(event.getEntity()));
        modBus.addListener(Declaring.class, PastureContent::declare);
        modBus.addListener(Registering.class, PastureContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(PastureScene::declare));
        }
    }
}
