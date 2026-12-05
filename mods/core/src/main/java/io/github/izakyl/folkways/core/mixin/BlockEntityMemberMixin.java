package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockEntity.class)
abstract class BlockEntityMemberMixin {

    @Inject(method = {"setLevel", "setRemoved"}, at = @At("HEAD"))
    private void folkways$forgetMember(CallbackInfo callback) {
        ColonyMemberWrites.forgetMember((BlockEntity) (Object) this);
    }

    @Inject(method = {"setLevel", "clearRemoved", "loadWithComponents", "loadCustomOnly"}, at = @At("RETURN"))
    private void folkways$trackMember(CallbackInfo callback) {
        ColonyMemberWrites.trackMember((BlockEntity) (Object) this);
    }

    @Inject(method = "setData", at = @At("RETURN"))
    private void folkways$setMember(AttachmentType<?> type, Object data, CallbackInfoReturnable<Object> callback) {
        if (type == FolkwaysAttachments.COLONY_MEMBER.get()) {
            ColonyMemberWrites.trackMember((BlockEntity) (Object) this);
        }
    }

    @Inject(method = "removeData", at = @At("RETURN"))
    private void folkways$removeMember(AttachmentType<?> type, CallbackInfoReturnable<Object> callback) {
        if (type == FolkwaysAttachments.COLONY_MEMBER.get()) {
            ColonyMemberWrites.forgetMember((BlockEntity) (Object) this);
        }
    }
}
