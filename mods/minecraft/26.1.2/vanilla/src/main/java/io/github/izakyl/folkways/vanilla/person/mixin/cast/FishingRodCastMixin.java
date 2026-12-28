package io.github.izakyl.folkways.vanilla.person.mixin.cast;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.FishingRodCast;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FishingRodCast.class)
abstract class FishingRodCastMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void folkways$cast(ItemStack stack, ClientLevel level, LivingEntity owner, int seed,
            ItemDisplayContext display, CallbackInfoReturnable<Boolean> result) {
        if (owner instanceof ResidentEntity resident && stack == resident.getMainHandItem()
                && resident.castLine().isPresent()) {
            result.setReturnValue(true);
        }
    }
}
