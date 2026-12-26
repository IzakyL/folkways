package io.github.izakyl.folkways.vanilla.pasture;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class PasturePlugin {

    private PasturePlugin() {
    }

    public static void install(IEventBus modBus) {
        MinecraftForge.EVENT_BUS.addListener((BabyEntitySpawnEvent event) ->
            BreedingPerks.born(event.getParentA(), event.getParentB(), event.getChild()));

        modBus.addListener(PastureContent::declare);
        modBus.addListener(PastureContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(PastureScene::declare));
        }
    }
}
