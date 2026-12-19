package io.github.izakyl.folkways.core.shell;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.equipment.api.WornGearLayers;
import io.github.izakyl.folkways.core.shell.accessories.AccessoriesLayers;
import io.github.izakyl.folkways.core.shell.curios.CuriosLayers;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.BackpackLayers;

/** Hands residents' renderers the worn-gear layers of the frameworks installed, in a player renderer's order. */
public final class WornGear {
    private WornGear() {
    }

    public static void install() {
        if (GameRuntime.isLoaded("sophisticatedbackpacks")) {
            WornGearLayers.register(BackpackLayers::worn);
        }
        // With a Curios compatibility layer, Curios items render through Accessories' layer instead.
        if (GameRuntime.isLoaded("curios") && !GameRuntime.isLoaded("cclayer")
            && !GameRuntime.isLoaded("accessories_compat_layer")) {
            WornGearLayers.register(CuriosLayers::worn);
        }
        if (GameRuntime.isLoaded("accessories")) {
            WornGearLayers.register(AccessoriesLayers::worn);
        }
    }
}
