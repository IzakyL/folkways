package io.github.izakyl.folkways.vanilla.fishing;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class FishingPlugin {

    private FishingPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(FishingContent::declare);
        modBus.addListener(FishingContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(FishingScene::declare));
        }
    }
}
