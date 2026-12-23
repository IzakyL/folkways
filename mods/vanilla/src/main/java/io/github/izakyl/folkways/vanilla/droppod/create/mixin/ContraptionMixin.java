package io.github.izakyl.folkways.vanilla.droppod.create.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.piston.PistonContraption;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.create.PodLoading;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Contraption.class)
abstract class ContraptionMixin {
    @WrapOperation(method = "moveBlock", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState folkways$scan(Level level, BlockPos pos, Operation<BlockState> original,
                                     @Local(argsOnly = true) Direction movement) {
        BlockState state = original.call(level, pos);
        if ((Object) this instanceof PistonContraption && (movement == null || movement.getAxis() == Direction.Axis.Y)) {
            return PodLoading.contents(level, pos, state);
        }
        return state;
    }

    @ModifyReturnValue(method = "capture", at = @At("RETURN"))
    private Pair<StructureBlockInfo, BlockEntity> folkways$capture(Pair<StructureBlockInfo, BlockEntity> result,
            Level level, BlockPos pos) {
        if ((Object) this instanceof PistonContraption
            && level.getBlockEntity(pos) instanceof LauncherBlockEntity tube && tube.contained() != null) {
            return Pair.of(tube.contained(), null);
        }
        return result;
    }

    @WrapOperation(method = "addBlocksToWorld", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/contraptions/Contraption;customBlockPlacement(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean folkways$place(Contraption self, LevelAccessor level, BlockPos pos, BlockState state,
                                    Operation<Boolean> original, @Local StructureBlockInfo info) {
        if (self instanceof PistonContraption && PodLoading.place(level, pos, state, info)) return true;
        return original.call(self, level, pos, state);
    }

    @WrapOperation(method = "removeBlocksFromWorld", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/contraptions/Contraption;customBlockRemoval(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean folkways$remove(Contraption self, LevelAccessor level, BlockPos pos, BlockState state,
                                     Operation<Boolean> original) {
        if (self instanceof PistonContraption && PodLoading.remove(level, pos, state)) return true;
        return original.call(self, level, pos, state);
    }
}
