package io.github.izakyl.folkways.vanilla.orders;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class OrdersPlugin {

    private OrdersPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(OrdersContent::declare);
        modBus.addListener(OrdersContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(OrdersScene::declare));
        }
    }
}
