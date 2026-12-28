package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeEvents;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
abstract class ExplosionDamageMixin {
    @Shadow @Final private Level level;

    @Inject(method = "finalizeExplosion", at = @At("HEAD"))
    private void folkways$damage(boolean particles, CallbackInfo callback) {
        ChangeEvents.explosion(level, ((Explosion) (Object) this).getToBlow());
    }
}
