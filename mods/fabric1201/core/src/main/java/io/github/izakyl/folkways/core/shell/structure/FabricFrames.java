package io.github.izakyl.folkways.core.shell.structure;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.fabricmc.api.ModInitializer;

public final class FabricFrames implements ModInitializer {
    @Override
    public void onInitialize() {
        if (OptionalIntegrations.VALKYRIEN_SKIES.enabled()) {
            WorldSpaces.install(new ValkyrienSpaces());
        }
    }
}
