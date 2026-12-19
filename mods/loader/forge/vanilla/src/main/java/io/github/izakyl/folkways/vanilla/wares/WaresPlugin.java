package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class WaresPlugin {
    static final SoundEvent CRAFTING_SOUND = SoundEvents.WOOD_PLACE;

    private WaresPlugin() {
    }

    public static void install(IEventBus modBus) {
        WaresBlockEntities.register(modBus);
        MinecraftForge.EVENT_BUS.addListener(WaresContent::coverageChanged);
        modBus.addListener(WaresContent::declare);
        modBus.addListener(WaresContent::enroll);
        modBus.addListener((RegisteringUi event) -> event.outline(WaresContent::otherHalf));
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(WorkshopScene::declare));
        }
    }
}
