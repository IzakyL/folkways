package io.github.izakyl.folkways.core.shell.cookery;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.cookery.api.Appliances;
import io.github.izakyl.folkways.core.shell.cookery.api.RackPorts;
import net.fabricmc.api.ModInitializer;

public final class FabricCookery implements ModInitializer {
    @Override
    public void onInitialize() {
        if (OptionalIntegrations.COOKERY.enabled()) {
            Appliances.register();
            RackPorts.register();
        }
    }
}
