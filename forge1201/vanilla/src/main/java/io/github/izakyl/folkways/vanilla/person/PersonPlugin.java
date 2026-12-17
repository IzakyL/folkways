package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.walk.Doorways;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class PersonPlugin {
    private PersonPlugin() {
    }

    public static void install(IEventBus bus) {
        bus.addListener(PersonBody::declare);
        bus.addListener(PersonBody::relate);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Doorways.forgetServer());
        MinecraftForge.EVENT_BUS.addListener(Doorways::onLeaveLevel);
    }
}
