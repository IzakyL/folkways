package io.github.izakyl.folkways.core.guide;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.util.Arrays;
import net.neoforged.fml.ModList;

/** Connects packaged chapter requirements to Core's startup integration decisions. */
public final class GuideAvailability {

    private GuideAvailability() {
    }

    public static boolean enabled(String modId) {
        return ModList.get().isLoaded(modId) && Arrays.stream(OptionalIntegrations.values())
            .filter(integration -> integration.modId().equals(modId)).allMatch(OptionalIntegrations::enabled);
    }
}
