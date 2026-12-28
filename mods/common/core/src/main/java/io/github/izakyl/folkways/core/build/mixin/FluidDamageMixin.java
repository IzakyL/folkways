package io.github.izakyl.folkways.core.build.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
public abstract class FluidDamageMixin {

    @Inject(method = "spreadTo", at = @At("HEAD"), require = 1)
    private void folkways$fluidDamage(LevelAccessor level, BlockPos pos, BlockState state,
            Direction direction, FluidState fluid, CallbackInfo callback) {
        ChangeCauses.environmental(level, pos);
    }
}
