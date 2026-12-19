package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

public final class WaresPlugin {
    static final SoundEvent CRAFTING_SOUND = SoundEvents.CRAFTER_CRAFT;

    private WaresPlugin() {
    }

    public static void install(IEventBus modBus) {
        WaresBlockEntities.register(modBus);
        NeoForge.EVENT_BUS.addListener(DefinedFacilities.CoverageChanged.class, WaresContent::coverageChanged);
        modBus.addListener(Declaring.class, WaresContent::declare);
        modBus.addListener(Registering.class, WaresContent::enroll);
        modBus.addListener(RegisteringUi.class, event -> event.outline(WaresContent::otherHalf));
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(WorkshopScene::declare));
        }
    }
}
