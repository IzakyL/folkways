package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.ChangeEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class BlockChangesMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
        at = @At("RETURN"))
    private void folkways$placed(BlockPos pos, BlockState state, int flags, int recursion,
            CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ()) {
            ChangeEvents.placed((Level) (Object) this, pos);
        }
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
        at = @At("RETURN"))
    private void folkways$grief(BlockPos pos, boolean drop, Entity entity, int recursion,
            CallbackInfoReturnable<Boolean> callback) {
        if (entity instanceof Monster && callback.getReturnValueZ()) {
            ChangeCauses.environmental((Level) (Object) this, pos);
        }
    }
}
