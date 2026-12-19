package io.github.izakyl.folkways.core.shell.tacz;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

public final class TaczIntegration {
    private TaczIntegration() {
    }

    public static void install(IEventBus modBus) {
        TaczPlugin.install();
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(TaczPlugin::registerWeapons));
    }
}
