package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;

public final class FarmingPlugin {

    private FarmingPlugin() {
    }

    public static void install(IEventBus modBus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FarmingPlugin::grown);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FarmingPlugin::loaded);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FarmingPlugin::chunkLoaded);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FarmingPlugin::unloaded);
        modBus.addListener(Declaring.class, FarmingContent::declare);
        modBus.addListener(Registering.class, FarmingContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(FarmingScene::declare));
        }
    }

    private static void grown(CropGrowEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CropCare.grown(level, event.getPos());
        }
    }

    private static void loaded(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CropCare.refresh(level);
        }
    }

    private static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            CropCare.refresh(level).validate(chunk);
        }
    }

    private static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CropCare.unloaded(level);
        }
    }
}
