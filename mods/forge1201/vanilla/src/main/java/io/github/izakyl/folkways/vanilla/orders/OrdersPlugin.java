package io.github.izakyl.folkways.vanilla.orders;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class OrdersPlugin {

    private OrdersPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(OrdersContent::declare);
        modBus.addListener(OrdersContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(OrdersScene::declare);
        }
    }
}
