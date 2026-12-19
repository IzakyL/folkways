package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.create.dispatch.MailGate;
import io.github.izakyl.folkways.vanilla.create.VanillaCreateConfig;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;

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
            modBus.addListener(DispatchScene::declare);
        }
    }

    private static void regrant(ModConfigEvent event) {
        if (event.getConfig().getSpec() == VanillaCreateConfig.SPEC) {
            PerkPool.regrant();
        }
    }
}
