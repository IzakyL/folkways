package io.github.izakyl.folkways.core.shell.chiselsandbits;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

public final class CandBIntegration {
    public static final String CONFIG = "folkways_core-chiselsandbits-server.toml";

    private CandBIntegration() {
    }

    public static void install(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CandBConfig.SPEC, CONFIG);
        bus.addListener(CandBIntegration::setup);
        if (io.github.izakyl.folkways.core.base.ModBootstrap.client()) {
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CandBModels::setup));
        }
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(CandBSchematicBridge::setup);
    }
}
