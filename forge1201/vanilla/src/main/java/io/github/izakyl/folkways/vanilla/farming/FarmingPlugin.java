package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class FarmingPlugin {

    private FarmingPlugin() {
    }

    public static void install(IEventBus modBus) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(CropCare::grown);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(CropCare::loaded);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(CropCare::chunkLoaded);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(CropCare::unloaded);
        modBus.addListener(FarmingContent::declare);
        modBus.addListener(FarmingContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(FarmingScene::declare);
        }
    }
}
