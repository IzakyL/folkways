package io.github.izakyl.folkways.vanilla.mixin;

import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CombatTracker.class)
abstract class CombatTrackerMixin {
    @Shadow @Final private LivingEntity mob;

    // CombatTracker receives the actual hit after armor and absorption on both game versions.
    @Inject(method = "recordDamage", at = @At("TAIL"))
    private void folkways$damaged(DamageSource source, float amount, CallbackInfo callback) {
        LivingContent.damaged(mob, source, amount);
    }
}
