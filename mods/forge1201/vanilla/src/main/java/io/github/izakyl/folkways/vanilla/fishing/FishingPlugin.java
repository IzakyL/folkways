package io.github.izakyl.folkways.vanilla.fishing;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class FishingPlugin {

    private FishingPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(FishingContent::declare);
        modBus.addListener(FishingContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(FishingScene::declare);
        }
    }
}
