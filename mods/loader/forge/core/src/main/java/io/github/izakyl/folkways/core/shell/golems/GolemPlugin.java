package io.github.izakyl.folkways.core.shell.golems;

import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import io.github.izakyl.folkways.core.shell.golems.resident.Golems;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class GolemPlugin {

    private GolemPlugin() {
    }

    public static void install(IEventBus modBus) {
        Golems.register();
        modBus.addListener((Declaring event) -> {
            Golems.install();
            GolemContent.declare(event);
            GolemKinds.declare(event);
        });
        modBus.addListener((Relating event) -> GolemKinds.relate(event));
        modBus.addListener((Registering event) -> {
            GolemContent.enroll(event);
            GolemKinds.enroll(event);
        });
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(GolemScene::declare));
        }
    }
}
