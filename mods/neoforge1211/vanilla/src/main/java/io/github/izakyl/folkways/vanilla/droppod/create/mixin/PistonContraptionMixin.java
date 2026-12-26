package io.github.izakyl.folkways.vanilla.droppod.create.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.contraptions.piston.PistonContraption;
import io.github.izakyl.folkways.vanilla.droppod.create.PodLoading;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PistonContraption.class)
abstract class PistonContraptionMixin {
    @Shadow protected Direction orientation;

    @WrapOperation(method = "addToInitialFrontier", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", ordinal = 1))
    private BlockState folkways$scan(Level level, BlockPos pos, Operation<BlockState> original) {
        BlockState state = original.call(level, pos);
        return orientation.getAxis() == Direction.Axis.Y ? PodLoading.contents(level, pos, state) : state;
    }
}
