package io.github.izakyl.folkways.core.front.client.mixin;

import io.github.izakyl.folkways.core.front.client.Overhead;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class OverheadProjectionMixin {
    @Inject(method = "getProjectionMatrix", at = @At("RETURN"), cancellable = true)
    private void folkways$overheadLens(double fov, CallbackInfoReturnable<Matrix4f> callback) {
        Minecraft minecraft = Minecraft.getInstance();
        Overhead.lens(minecraft).filter(view -> view.retreat() > 0).ifPresent(view -> {
            float retreat = (float) view.retreat();
            float radius = minecraft.options.getEffectiveRenderDistance() * 16.0F;
            float aspect = minecraft.getWindow().getWidth() / (float) minecraft.getWindow().getHeight();
            float near = Math.max(.05F, retreat - 1.5F * radius);
            float far = minecraft.gameRenderer.getDepthFar();
            callback.setReturnValue(new Matrix4f().perspective((float) Math.toRadians(view.fov()), aspect,
                near, retreat + far).translate(0, 0, -retreat));
        });
    }
}
