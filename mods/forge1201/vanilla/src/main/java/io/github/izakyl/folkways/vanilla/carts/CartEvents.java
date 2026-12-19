package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.front.client.LookLineCards;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class CartEvents {
    private CartEvents() {
    }

    public static void install(IEventBus bus) {
        MinecraftForge.EVENT_BUS.addListener((LivingEvent.LivingTickEvent event) ->
            CartsPlugin.horseTick(event.getEntity()));
        WorldEvents.onLeave(CartsPlugin::removed);
        if (FMLEnvironment.dist.isClient()) {
            Client.install(bus);
        }
        bus.addListener(CartsPlugin::enroll);
        bus.addListener(CartsPlugin::declare);
    }

    private static final class Client {
        static void install(IEventBus bus) {
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CartsScene::declare));
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, (RenderLevelStageEvent event) -> {
                if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                    CartsCardRenderer.render(cart -> LookLineCards.queue(event, cart, CartsCards.lines(cart)));
                }
            });
        }
    }
}
