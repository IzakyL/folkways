package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.vanilla.wares.mixin.FurnaceAccessor;
import net.minecraft.world.Container;

final class FurnaceTimes {
    private FurnaceTimes() {
    }

    static int burning(Container machine) {
        return machine instanceof FurnaceAccessor furnace ? furnace.folkways$burns() : 0;
    }

    static int cooked(Container machine) {
        return machine instanceof FurnaceAccessor furnace ? furnace.folkways$cooked() : 0;
    }

    static int total(Container machine) {
        return machine instanceof FurnaceAccessor furnace ? furnace.folkways$cooks() : 0;
    }
}
