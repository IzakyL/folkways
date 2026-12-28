package io.github.izakyl.folkways.core.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Both fields are Forge additions, so they keep the same names in packaged games.
@Mixin(FenceGateBlock.class)
public interface FenceGateSounds {
    @Accessor(value = "openSound", remap = false)
    SoundEvent folkways$openSound();

    @Accessor(value = "closeSound", remap = false)
    SoundEvent folkways$closeSound();
}
