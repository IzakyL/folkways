package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
public abstract class LevelMixin {

    @Inject(
        method = "blockEntityChanged(Lnet/minecraft/core/BlockPos;)V",
        at = @At("HEAD"),
        require = 1)
    private void folkways$observeColonyMemberWrite(BlockPos pos, CallbackInfo callback) {
        ColonyMemberWrites.observe((Level) (Object) this, pos);
    }

}
