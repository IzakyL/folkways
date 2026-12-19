package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.NamespaceIds;
import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

final class V6_BuildNamespaces implements Step {
    // Colony keeps, vocation settings and resident XP, and authored draft pattern ids.
    private static final Map<String, String> IDS = Map.ofEntries(
        Map.entry("folkways_vanilla:build", "folkways_core:build"),
        Map.entry("folkways_vanilla:building", "folkways_core:building"),
        Map.entry("folkways_vanilla:inline", "folkways_core:inline"));
    private final Surface surface;

    private V6_BuildNamespaces(Surface surface) {
        this.surface = surface;
    }

    static void register() {
        NamespaceIds.register(IDS);
        for (Surface surface : Surface.values()) {
            Upgrades.part("core/build_namespaces", new V6_BuildNamespaces(surface));
        }
    }

    @Override
    public int target() {
        return 6;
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
