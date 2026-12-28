package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.core.registries.BuiltInRegistries;

public final class CandBIntegration {
    private CandBIntegration() {
    }

    public static void install() {
        if (!OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            return;
        }
        // Fabric can initialize either mod first. Include later registrations too.
        var bridge = CandBSchematicBridge.setup();
        RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((rawId, id, block) ->
            bridge.register(block));
        if (ModBootstrap.client()) {
            CandBModels.setup();
            RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((rawId, id, block) ->
                CandBModels.register(block));
        }
    }
}
