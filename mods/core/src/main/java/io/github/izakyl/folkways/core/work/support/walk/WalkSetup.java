package io.github.izakyl.folkways.core.work.support.walk;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.resident.api.PathProbes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Walking on foot, the gait every resident kind can name. */
public final class WalkSetup {

    private WalkSetup() {
    }

    public static void install(IEventBus modBus) {
        PathProbes.install(ResidentPathNavigation::new);
        modBus.addListener(Declaring.class, event -> event.locomotion(Walking.INSTANCE));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> Doorways.forgetServer());
        NeoForge.EVENT_BUS.addListener(Doorways::onLeaveLevel);
    }
}
