package io.github.izakyl.folkways.assistant.mixin;

import io.github.izakyl.folkways.assistant.sandbox.SandboxPlatform;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class SandboxEntityMixin {
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void folkways$admit(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!SandboxPlatform.admits((ServerLevel) (Object) this, entity)) {
            callback.setReturnValue(false);
        }
    }
}
