package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
abstract class BlockEntityMemberMixin {

    @Inject(method = {"setLevel", "setRemoved"}, at = @At("HEAD"))
    private void folkways$forgetMember(CallbackInfo callback) {
        ColonyMemberWrites.forgetMember((BlockEntity) (Object) this);
    }

    @Inject(method = {"setLevel", "clearRemoved", "load"}, at = @At("RETURN"))
    private void folkways$trackMember(CallbackInfo callback) {
        ColonyMemberWrites.trackMember((BlockEntity) (Object) this);
    }
}
