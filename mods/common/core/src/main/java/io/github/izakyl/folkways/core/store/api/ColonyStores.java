package io.github.izakyl.folkways.core.store.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.resources.ResourceLocation;

/** The containers a colony has registered as its stores: where its residents put goods away and fetch them from. */
public final class ColonyStores {

    /** The delegation a store is held under, and the owner its stores are offered by. */
    public static final ResourceLocation ID = PlatformIds.of("folkways_core", "store");

    private ColonyStores() {
    }
}
