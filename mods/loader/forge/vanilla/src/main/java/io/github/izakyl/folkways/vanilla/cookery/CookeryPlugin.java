package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneDrive;
import io.github.izakyl.folkways.vanilla.cookery.tavern.TavernCounters;
import java.util.function.BiConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class CookeryPlugin {
    private CookeryPlugin() {
    }

    public static void onJoin(BiConsumer<Entity, Level> listener) {
        MinecraftForge.EVENT_BUS.addListener(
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
        modBus.addListener(CookeryPlugin::declare);
        modBus.addListener(CookeryContent::relate);
        modBus.addListener(CookeryContent::enroll);
    }

    private static void declare(Declaring event) {
        MinecraftForge.EVENT_BUS.addListener(CookeryContent::coverageChanged);
        CookeryContent.declare(event);
    }
}
