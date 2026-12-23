package io.github.izakyl.folkways.vanilla.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Drops the old accumulated fatigue from the living bag; fatigue now follows the schedule's sleep slots. */
public final class V10_ScheduleFatigue implements Step {

    @Override
    public int target() {
        return 10;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag entry : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag keeps = ((CompoundTag) entry).getCompound("keeps");
            CompoundTag living = keeps.getCompound("folkways_vanilla:living");
            if (!living.isEmpty()) {
                living.remove("rest");
            }
        }
    }
}
