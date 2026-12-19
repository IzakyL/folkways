package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.shell.create.dispatch.MailGate;
import io.github.izakyl.folkways.vanilla.create.VanillaCreateConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class DispatchPlugin {

    private DispatchPlugin() {
    }

    public static void install(IEventBus modBus) {
        MailGate.install((colony, order, train, station) -> colony
            .service(DispatchContent.ID, DispatchPresence.class)
            .flatMap(presence -> presence.boards(order, train, station)));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> DispatchRoutes.forgetServer());
        modBus.addListener((ModConfigEvent.Loading event) -> DispatchPlugin.regrant(event));
        modBus.addListener((ModConfigEvent.Reloading event) -> DispatchPlugin.regrant(event));
        modBus.addListener(DispatchContent::declare);
        modBus.addListener(DispatchContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DispatchScene::declare));
        }
    }

    private static void regrant(ModConfigEvent event) {
        if (event.getConfig().getSpec() == VanillaCreateConfig.SPEC) {
            PerkPool.regrant();
        }
    }
}
