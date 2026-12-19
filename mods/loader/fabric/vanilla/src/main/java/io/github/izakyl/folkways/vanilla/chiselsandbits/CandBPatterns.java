package io.github.izakyl.folkways.vanilla.chiselsandbits;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;

public final class CandBPatterns {
    private CandBPatterns() {
    }

    public static void install() {
        if (OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            var container = FabricLoader.getInstance().getModContainer(FolkwaysVanillaMod.ID).orElseThrow();
            ResourceManagerHelper.registerBuiltinResourcePack(
                PlatformIds.of(FolkwaysVanillaMod.ID, "chiselsandbits"), "chiselsandbits", container, true);
        }
    }
}
