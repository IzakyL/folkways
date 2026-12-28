package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Existing equipment profiles allow combat and leave the resident's shift unchanged. */
public final class V9_ProfileDuty implements Step {
    @Override
    public int target() {
        return 9;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag colony : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag equipment = ((CompoundTag) colony).getCompound("keeps").getCompound("folkways_core:equipment");
            for (Tag row : equipment.getList("profiles", Tag.TAG_COMPOUND)) {
                CompoundTag profile = (CompoundTag) row;
                profile.putBoolean("engage", true);
                CompoundTag inherited = new CompoundTag();
                inherited.putInt("start", -1);
                inherited.putInt("end", -1);
                profile.put("shift", inherited);
            }
        }
    }
}
