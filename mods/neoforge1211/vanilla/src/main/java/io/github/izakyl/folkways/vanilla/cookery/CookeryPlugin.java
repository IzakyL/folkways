package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.util.function.BiConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

public final class CookeryPlugin {
    private CookeryPlugin() {
    }

    public static void onJoin(BiConsumer<Entity, Level> listener) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (EntityJoinLevelEvent event) -> listener.accept(event.getEntity(), event.getLevel()));
    }

    public static void install(IEventBus modBus) {
        if (OptionalIntegrations.TAVERN.enabled()) {
            io.github.izakyl.folkways.vanilla.cookery.tavern.TavernCounters.register(modBus);
        }
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CookeryScenes::declare));
        }
        onJoin(io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneDrive::joined);
        modBus.addListener(Declaring.class, CookeryContent::declare);
        modBus.addListener(io.github.izakyl.folkways.core.extension.api.Relating.class, event ->
            event.defaultParticipation(io.github.izakyl.folkways.vanilla.person.PersonBody.ID,
                io.github.izakyl.folkways.core.resident.api.Stake.urge(CookeryContent.ID),
                io.github.izakyl.folkways.core.resident.api.Participation.ALWAYS));
        modBus.addListener(Registering.class, CookeryContent::enroll);
    }
}
