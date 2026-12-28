package io.github.izakyl.folkways.vanilla.fishing;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class FishingPlugin {

    private FishingPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(Declaring.class, FishingContent::declare);
        modBus.addListener(Registering.class, FishingContent::enroll);
        if (ModBootstrap.client()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(FishingScene::declare));
        }
    }
}
