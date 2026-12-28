package io.github.izakyl.folkways.core.shell.mixin;

import io.github.izakyl.folkways.core.world.api.EntityData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityDataAccessor extends EntityData.Access {

    @Accessor(value = "persistentData", remap = false)
    CompoundTag folkways$persistentData();
}
