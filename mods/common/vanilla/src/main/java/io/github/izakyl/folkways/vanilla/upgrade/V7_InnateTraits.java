package io.github.izakyl.folkways.vanilla.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class V7_InnateTraits implements Step {
    @Override
    public int target() {
        return 7;
    }

    @Override
    public Surface surface() {
        return Surface.ENTITY;
    }

    @Override
    public void apply(CompoundTag raw) {
        if (raw.getString("id").equals("folkways_vanilla:resident")
                && !raw.contains("innate_traits", Tag.TAG_LIST)) {
            // Absence requests a UUID-seeded draw in the entity reader, where the world registry is available.
            // An explicitly saved empty list must not request a new draw.
            raw.remove("innate_traits");
        }
        if (raw.getString("id").equals("folkways_vanilla:resident") && !raw.contains("family", Tag.TAG_LIST)) {
            raw.put("family", new net.minecraft.nbt.ListTag());
        }
    }
}
