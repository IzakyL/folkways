package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;

public final class GroundworkPlugin {

    private GroundworkPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(Declaring.class, GroundworkContent::declare);
        modBus.addListener(Registering.class, GroundworkContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(GroundworkScene::declare));
        }
    }

    static BlockState grass() {
        return Blocks.SHORT_GRASS.defaultBlockState();
    }
}
