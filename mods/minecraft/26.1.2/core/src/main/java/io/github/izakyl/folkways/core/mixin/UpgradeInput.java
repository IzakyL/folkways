package io.github.izakyl.folkways.core.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.TagValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TagValueInput.class)
public interface UpgradeInput {
    @Accessor("input")
    CompoundTag folkways$raw();
}
