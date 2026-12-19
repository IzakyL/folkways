package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.work.api.Voxelizer;
import mod.chiselsandbits.block.ChiseledBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

public final class CandBIntegration {
    public static final String CONFIG = "folkways_core-chiselsandbits-server.toml";

    private CandBIntegration() {
    }

    public static void install(IEventBus bus, FMLJavaModLoadingContext container) {
        container.registerConfig(ModConfig.Type.SERVER, CandBConfig.SPEC, CONFIG);
        bus.addListener(CandBIntegration::setup);
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
            bus.addListener(CandBModels::setup);
        }
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            Voxelizer.register(new CandBVoxelizer());
            CandBSchematicBridge bridge = new CandBSchematicBridge();
            BuiltInRegistries.BLOCK.stream().filter(block -> block instanceof ChiseledBlock)
                .forEach(block -> StructureCompat.register(block, bridge));
        });
    }
}
