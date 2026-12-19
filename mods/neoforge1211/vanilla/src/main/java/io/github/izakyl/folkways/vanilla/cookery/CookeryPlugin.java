package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneDrive;
import io.github.izakyl.folkways.vanilla.cookery.orchard.OrchardSupport;
import io.github.izakyl.folkways.vanilla.cookery.tavern.TavernCounters;
import java.util.function.BiConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

public final class CookeryPlugin {
    private CookeryPlugin() {
    }

    public static void onJoin(BiConsumer<Entity, Level> listener) {
        NeoForge.EVENT_BUS.addListener(
            (EntityJoinLevelEvent event) -> listener.accept(event.getEntity(), event.getLevel()));
    }

    public static void install(IEventBus modBus) {
        if (OptionalIntegrations.TAVERN.enabled()) {
            TavernCounters.register(modBus);
        }
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CookeryScenes::declare));
        }
        onJoin(MillstoneDrive::joined);
        modBus.addListener(Declaring.class, CookeryPlugin::declare);
        modBus.addListener(Relating.class, CookeryContent::relate);
        modBus.addListener(Registering.class, CookeryContent::enroll);
    }

    private static void declare(Declaring event) {
        NeoForge.EVENT_BUS.addListener(DefinedFacilities.CoverageChanged.class, CookeryContent::coverageChanged);
        CookeryContent.declare(event);
        if (OptionalIntegrations.ORCHARD.enabled()) OrchardSupport.register();
    }
}
