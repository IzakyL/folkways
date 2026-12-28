package io.github.izakyl.folkways.vanilla.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** The flat default reserve is replaced by farm capacity; per-kind overrides remain unchanged. */
public final class V8_PlotSeedReserves implements Step {
    @Override
    public int target() {
        return 8;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag value : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            ((CompoundTag) value).getCompound("keeps").getCompound("folkways_core:facilities")
                .getCompound("colony").getCompound("folkways_vanilla:composting").remove("default_reserve");
        }
    }
}
