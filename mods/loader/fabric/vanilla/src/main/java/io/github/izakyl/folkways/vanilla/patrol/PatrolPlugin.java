package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import io.github.izakyl.folkways.vanilla.combat.weapon.MountGear;

public final class PatrolPlugin {

    private PatrolPlugin() {
    }

    public static void install() {
        PatrolCombat.install();
        PlatformModEvent.listen(Declaring.class, PatrolContent::declare);
        PlatformModEvent.listen(Registering.class, PatrolContent::enroll);
        WorldEvents.afterTick(Wards::refresh);
        MountGear.listen();
    }
}
