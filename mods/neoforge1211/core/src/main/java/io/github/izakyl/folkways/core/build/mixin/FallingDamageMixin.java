package io.github.izakyl.folkways.core.build.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FallingBlockEntity.class)
public abstract class FallingDamageMixin {

    @Inject(method = "fall", at = @At("HEAD"), require = 1)
    private static void folkways$fallingDamage(Level level, BlockPos pos, BlockState state,
            CallbackInfoReturnable<FallingBlockEntity> callback) {
        ChangeCauses.environmental(level, pos);
    }
}
