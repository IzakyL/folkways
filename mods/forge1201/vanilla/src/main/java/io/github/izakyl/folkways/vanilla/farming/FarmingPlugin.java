package io.github.izakyl.folkways.vanilla.farming;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.BlockEvent.CropGrowEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class FarmingPlugin {

    private FarmingPlugin() {
    }

    public static void install(IEventBus modBus) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(FarmingPlugin::grown);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(FarmingPlugin::loaded);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(FarmingPlugin::chunkLoaded);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(FarmingPlugin::unloaded);
        modBus.addListener(FarmingContent::declare);
        modBus.addListener(FarmingContent::enroll);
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
