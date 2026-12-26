package io.github.izakyl.folkways.vanilla.tacz;

import io.github.izakyl.folkways.core.shell.tacz.TaczGuns;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class TaczResidentIntegration {
    private TaczResidentIntegration() {
    }

    public static void install(IEventBus modBus, FMLJavaModLoadingContext container) {
        String config = "folkways_core-tacz-server.toml";
        container.registerConfig(ModConfig.Type.SERVER, TaczConfig.SPEC, config);
        TaczGuns.install(new TaczGuns.Policy() {
            @Override
            public boolean allowed(ResourceLocation gun) {
                return TaczConfig.allowed(gun);
            }

            @Override
            public double rangeCap() {
                return TaczConfig.rangeCap();
            }

            @Override
            public double range(ResourceLocation gun) {
                return TaczConfig.range(gun);
            }
        });
        if (FMLEnvironment.dist.isClient()) {
            TaczClient.install();
        }
    }
}
