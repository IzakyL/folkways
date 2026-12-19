package io.github.izakyl.folkways.core.shell.appleskin;

import io.github.izakyl.folkways.core.front.client.Overhead;
import squeek.appleskin.api.AppleSkinApi;
import squeek.appleskin.api.event.HUDOverlayEvent;

/** Fabric AppleSkin draws through its own events, separately from the vanilla status bars. */
public final class AppleSkinOverhead implements AppleSkinApi {
    @Override
    public void registerEvents() {
        HUDOverlayEvent.Saturation.EVENT.register(AppleSkinOverhead::hide);
        HUDOverlayEvent.Exhaustion.EVENT.register(AppleSkinOverhead::hide);
        HUDOverlayEvent.HungerRestored.EVENT.register(AppleSkinOverhead::hide);
        HUDOverlayEvent.HealthRestored.EVENT.register(AppleSkinOverhead::hide);
    }

    private static void hide(HUDOverlayEvent event) {
        if (Overhead.on()) {
            event.isCanceled = true;
        }
    }
}
