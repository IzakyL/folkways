package io.github.izakyl.folkways.vanilla.droppod.create.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import io.github.izakyl.folkways.vanilla.droppod.create.PodLoading;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "rbasamoyai.createbigcannons.cannon_loading.CannonLoadingContraption", remap = false)
abstract class CbcLoaderMixin {
    @ModifyReturnValue(method = "isValidLoadBlock", at = @At("RETURN"))
    private boolean folkways$acceptPods(boolean result, BlockState state, Level level, BlockPos pos) {
        return result || state.getBlock() instanceof PodBlock;
    }

    @WrapOperation(method = {"addToInitialFrontier", "moveBlock"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState folkways$scan(Level level, BlockPos pos, Operation<BlockState> original) {
        return PodLoading.contents(level, pos, original.call(level, pos));
    }
}
