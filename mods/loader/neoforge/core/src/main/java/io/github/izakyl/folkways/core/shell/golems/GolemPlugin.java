package io.github.izakyl.folkways.core.shell.golems;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import io.github.izakyl.folkways.core.shell.golems.resident.Golems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class GolemPlugin {

    private GolemPlugin() {
    }

    public static void install(IEventBus modBus) {
        Golems.register(modBus);
        modBus.addListener(Declaring.class, event -> {
            Golems.install();
            GolemContent.declare(event);
            GolemKinds.declare(event);
        });
        modBus.addListener(Relating.class, GolemKinds::relate);
        modBus.addListener(Registering.class, event -> {
            GolemContent.enroll(event);
            GolemKinds.enroll(event);
        });
        if (ModBootstrap.client()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(GolemScene::declare));
        }
    }
}
