package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

public final class WaresPlugin {

    private WaresPlugin() {
    }

    public static void install(IEventBus modBus) {
        WaresBlockEntities.register(modBus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            io.github.izakyl.folkways.core.facility.api.DefinedFacilities.CoverageChanged.class, change ->
                io.github.izakyl.folkways.core.colony.api.Colonies.all(change.server()).forEach(colony ->
                    colony.service(WaresContent.ID, WaresPresence.class)
                        .ifPresent(presence -> presence.refresh(change.server()))));
        modBus.addListener(Declaring.class, WaresContent::declare);
        modBus.addListener(Registering.class, WaresContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(WorkshopScene::declare);
        }
    }
}
