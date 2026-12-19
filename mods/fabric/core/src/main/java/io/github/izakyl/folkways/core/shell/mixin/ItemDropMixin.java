package io.github.izakyl.folkways.core.shell.mixin;

import io.github.izakyl.folkways.core.item.api.ItemDrops;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class ItemDropMixin {
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void folkways$captureItem(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (ItemDrops.intercept((ServerLevel) (Object) this, entity)) {
            result.setReturnValue(false);
        }
    }
}
