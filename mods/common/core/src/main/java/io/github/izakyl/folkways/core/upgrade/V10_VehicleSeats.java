package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Vehicle crews are no longer pinned to seats. A hull's `folkways_core:vehicle_crew` keeps its `owner` and home airport
 * but drops each `seatN` assignment, and a resident's `folkways_core:vehicle_seat` loan is dropped.
 */
public final class V10_VehicleSeats implements Step {
    private static final String CREW = "folkways_core:vehicle_crew";
    private static final String SEAT = "folkways_core:vehicle_seat";

    @Override
    public int target() {
        return 10;
    }

    @Override
    public Surface surface() {
        return Surface.ENTITY;
    }

    @Override
    public void apply(CompoundTag raw) {
        CompoundTag persistent = raw.getCompound("NeoForgeData");
        persistent.remove(SEAT);
        if (persistent.contains(CREW, Tag.TAG_COMPOUND)) {
            CompoundTag crew = persistent.getCompound(CREW);
            for (String key : List.copyOf(crew.getAllKeys())) {
                if (key.matches("seat\\d+")) {
                    crew.remove(key);
                }
            }
            if (crew.isEmpty()) {
                persistent.remove(CREW);
            }
        }
    }
}
