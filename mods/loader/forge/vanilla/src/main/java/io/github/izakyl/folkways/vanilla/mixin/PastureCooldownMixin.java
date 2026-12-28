package io.github.izakyl.folkways.vanilla.mixin;

import io.github.izakyl.folkways.vanilla.pasture.BreedingPerks;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AgeableMob.class)
abstract class PastureCooldownMixin {

    // Forge's LivingTickEvent fires before breeding and the age decrement. A
    // parent can start and decrement its cooldown in that same tick.
    @Inject(method = "aiStep", at = @At("RETURN"))
    private void folkways$pastureCooldown(CallbackInfo callback) {
        if ((Object) this instanceof Animal animal && animal.getAge() == 5999) {
            BreedingPerks.cooldown(animal);
        }
    }
}
