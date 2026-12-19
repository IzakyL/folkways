package io.github.izakyl.folkways.vanilla.groundwork;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class GroundworkPlugin {

    private GroundworkPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(GroundworkContent::declare);
        modBus.addListener(GroundworkContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(GroundworkScene::declare));
        }
    }

    static BlockState grass() {
        return Blocks.GRASS.defaultBlockState();
    }
}
