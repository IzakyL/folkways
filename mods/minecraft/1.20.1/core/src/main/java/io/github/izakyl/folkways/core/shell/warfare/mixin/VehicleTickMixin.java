package io.github.izakyl.folkways.core.shell.warfare.mixin;

import io.github.izakyl.folkways.core.shell.warfare.WarfareMount;
import io.github.izakyl.folkways.core.shell.warfare.WarfareVehicles;
import io.github.izakyl.folkways.core.shell.warfare.WarfareWeapons;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class VehicleTickMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"))
    private void folkways$beforeMovement(Entity entity, CallbackInfo ci) {
        WarfareVehicles.tick(entity);
    }

    @Inject(method = "tickNonPassenger", at = @At("RETURN"))
    private void folkways$coolWeapons(Entity entity, CallbackInfo ci) {
        WarfareWeapons.ticked(entity);
        WarfareMount.turn(entity);
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"))
    private void folkways$beforeRiding(Entity vehicle, Entity passenger, CallbackInfo ci) {
        WarfareVehicles.tick(passenger);
    }

    @Inject(method = "tickPassenger", at = @At("RETURN"))
    private void folkways$coolCrewWeapons(Entity vehicle, Entity passenger, CallbackInfo ci) {
        WarfareWeapons.ticked(passenger);
        WarfareMount.turn(passenger);
    }
}
