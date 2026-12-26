package io.github.izakyl.folkways.core.world.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class PersistentTags {
    private PersistentTags() {
    }

    public static CompoundTag get(Entity entity) {
        return entity.getPersistentData();
    }

    static CompoundTag existing(Entity entity) {
        return ((EntityData.Access) entity).folkways$persistentData();
    }

    public static CompoundTag get(BlockEntity entity) {
        return entity.getPersistentData();
    }

    static CompoundTag existing(BlockEntity entity) {
        return ((BlockEntities.Data) entity).folkways$persistentData();
    }
}
