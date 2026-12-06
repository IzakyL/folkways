package io.github.izakyl.folkways.core.guide;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;

/** Connects packaged chapter requirements to Core's startup integration decisions. */
public final class GuideAvailability {

    private GuideAvailability() {
    }

    public static boolean enabled(String modId) {
        return OptionalIntegrations.modEnabled(modId);
    }
}
