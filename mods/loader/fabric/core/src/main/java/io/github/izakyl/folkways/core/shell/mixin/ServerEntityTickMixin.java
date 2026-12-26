package io.github.izakyl.folkways.core.shell.mixin;

import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class ServerEntityTickMixin {
    @Inject(method = "tickNonPassenger", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;tick()V", shift = At.Shift.AFTER))
    private void folkways$afterTick(Entity entity, CallbackInfo ci) {
        WorldEvents.entityTicked((ServerLevel) (Object) this, entity);
    }

    @Inject(method = "tickPassenger", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;rideTick()V", shift = At.Shift.AFTER))
    private void folkways$afterRideTick(Entity vehicle, Entity passenger, CallbackInfo ci) {
        WorldEvents.entityTicked((ServerLevel) (Object) this, passenger);
    }
}
