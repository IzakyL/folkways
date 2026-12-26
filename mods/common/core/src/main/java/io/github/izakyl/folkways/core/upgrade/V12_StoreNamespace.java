package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.NamespaceIds;
import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/** Registering a store moved from Vanilla to Core: the claims a colony holds its stores under take Core's id. */
final class V12_StoreNamespace implements Step {
    private static final Map<String, String> IDS = Map.of("folkways_vanilla:store", "folkways_core:store");
    private final Surface surface;

    private V12_StoreNamespace(Surface surface) {
        this.surface = surface;
    }

    static void register() {
        NamespaceIds.register(IDS);
        for (Surface surface : Surface.values()) {
            Upgrades.part("core/store_namespace", new V12_StoreNamespace(surface));
        }
    }

    @Override
    public int target() {
        return 12;
    }

    @Override
    public Surface surface() {
        return surface;
    }

    @Override
    public void apply(CompoundTag raw) {
        NamespaceIds.rewrite(raw, IDS);
    }
}
