package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.client.LookLineCards;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class CartEvents {
    private CartEvents() {
    }

    public static void install(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Pre event) -> CartsPlugin.horseTick(event.getEntity()));
        WorldEvents.onLeave(CartsPlugin::removed);
        if (FMLEnvironment.dist.isClient()) {
            Client.install(bus);
        }
        bus.addListener(Registering.class, CartsPlugin::enroll);
        bus.addListener(Declaring.class, CartsPlugin::declare);
    }

    private static final class Client {
        static void install(IEventBus bus) {
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CartsScene::declare));
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (RenderLevelStageEvent event) -> {
                if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                    CartsCardRenderer.render(cart -> LookLineCards.queue(event, cart, CartsCards.lines(cart)));
                }
            });
        }
    }
}
