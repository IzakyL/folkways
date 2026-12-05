package io.github.izakyl.folkways.core.world.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

public final class EntityData {

    public interface Access {
        CompoundTag folkways$persistentData();
    }

    private EntityData() {
    }

    /** Existing NeoForge persistent data, or null; unlike getPersistentData this never creates a tag. */
    public static CompoundTag existing(Entity entity) {
        return ((Access) entity).folkways$persistentData();
    }
}
