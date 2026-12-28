package io.github.izakyl.folkways.assistant.mixin;

import io.github.izakyl.folkways.assistant.client.AssistantSetup;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class CaptureMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void folkways$beforeFrame(CallbackInfo callback) {
        AssistantSetup.beforeFrame();
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void folkways$captureFov(CallbackInfoReturnable<Double> callback) {
        AssistantSetup.fov(callback::setReturnValue);
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void folkways$hideHand(CallbackInfo callback) {
        if (AssistantSetup.capturing()) {
            callback.cancel();
        }
    }
}
