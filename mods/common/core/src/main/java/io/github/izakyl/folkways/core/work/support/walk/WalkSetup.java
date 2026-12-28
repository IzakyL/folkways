package io.github.izakyl.folkways.core.work.support.walk;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.resident.api.PathProbes;
import io.github.izakyl.folkways.core.world.api.WorldEvents;

/** Walking on foot, the gait every resident kind can name. */
public final class WalkSetup {

    private WalkSetup() {
    }

    public static void install() {
        PathProbes.install(ResidentPathNavigation::new);
        WorldEvents.onLeave(Doorways::onLeaveLevel);
    }

    public static void declare(Declaring event) {
        event.locomotion(Walking.INSTANCE);
    }

    public static void forgetServer() {
        Doorways.forgetServer();
    }
}
