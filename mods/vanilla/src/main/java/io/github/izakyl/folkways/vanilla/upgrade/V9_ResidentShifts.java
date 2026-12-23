package io.github.izakyl.folkways.vanilla.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Existing residents inherit the colony's flexible schedule. */
public final class V9_ResidentShifts implements Step {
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
        for (Tag entry : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag keeps = ((CompoundTag) entry).getCompound("keeps");
            keeps.getCompound("folkways_core:facilities").getCompound("colony")
                .getCompound("folkways_vanilla:patrol").remove("no_profile");
            CompoundTag living = keeps.getCompound("folkways_vanilla:living");
            if (!living.isEmpty()) {
                living.put("shifts", new ListTag());
            }
        }
    }
}
