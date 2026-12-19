package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class GroundworkPlugin {

    private GroundworkPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(GroundworkContent::declare);
        modBus.addListener(GroundworkContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(GroundworkScene::declare);
        }
    }
}
