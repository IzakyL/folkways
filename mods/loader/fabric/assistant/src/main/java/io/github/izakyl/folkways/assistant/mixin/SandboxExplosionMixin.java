package io.github.izakyl.folkways.assistant.mixin;

import io.github.izakyl.folkways.assistant.sandbox.Sandbox;
import io.github.izakyl.folkways.assistant.sandbox.SandboxPlatform;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
abstract class SandboxExplosionMixin {
    @Shadow @Final private Level level;

    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void folkways$suppressDamage(CallbackInfo callback) {
        if (Sandbox.is(level)) {
            SandboxPlatform.suppressedExplosion();
            callback.cancel();
        }
    }

    @Inject(method = "finalizeExplosion", at = @At("HEAD"), cancellable = true)
    private void folkways$suppressEffects(CallbackInfo callback) {
        if (Sandbox.is(level)) {
            callback.cancel();
        }
    }
}
