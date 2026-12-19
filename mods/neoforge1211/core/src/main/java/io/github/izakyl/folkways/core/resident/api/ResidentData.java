package io.github.izakyl.folkways.core.resident.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.util.INBTSerializable;

public interface ResidentData extends INBTSerializable<CompoundTag> {
    static boolean inWorld(Entity entity) {
        return entity.isAddedToLevel();
    }
}
