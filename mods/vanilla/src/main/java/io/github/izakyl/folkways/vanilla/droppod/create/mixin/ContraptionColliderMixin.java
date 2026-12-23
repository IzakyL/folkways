package io.github.izakyl.folkways.vanilla.droppod.create.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.contraptions.ContraptionCollider;
import com.simibubi.create.content.contraptions.TranslatingContraption;
import com.simibubi.create.content.contraptions.piston.PistonContraption;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ContraptionCollider.class)
abstract class ContraptionColliderMixin {
    @WrapOperation(method = "isCollidingWithWorld", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState folkways$aperture(Level level, BlockPos pos, Operation<BlockState> original,
            @Local(argsOnly = true) TranslatingContraption moving, @Local(argsOnly = true) Direction direction,
            @Local(ordinal = 1) BlockPos local) {
        BlockState state = original.call(level, pos);
        if (!(moving instanceof PistonContraption) || direction.getAxis() != Direction.Axis.Y) return state;
        var info = moving.getBlocks().get(local);
        if (level.getBlockEntity(pos) instanceof LauncherBlockEntity tube
            && info != null && info.state().getBlock() instanceof PodBlock && tube.contained() == null) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }
}
