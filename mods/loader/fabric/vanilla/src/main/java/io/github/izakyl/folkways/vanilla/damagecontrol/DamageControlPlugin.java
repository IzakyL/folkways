package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;

public final class DamageControlPlugin {
    private DamageControlPlugin() {
    }

    public static void install() {
        DamageControlContent.install();
        PlatformModEvent.listen(Declaring.class, DamageControlContent::declare);
        PlatformModEvent.listen(Registering.class, DamageControlContent::enroll);
        PlatformModEvent.listen(Registering.class, DamageControlPresence::enrollPanel);
    }
}
