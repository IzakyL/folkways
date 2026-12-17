package io.github.izakyl.folkways.core.shell.carts.mixin;

import com.jusipat.astikorcartsredux.entity.AbstractDrawnEntity;
import io.github.izakyl.folkways.core.shell.carts.CartIntegration;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractDrawnEntity.class, remap = false)
abstract class CartStockMixin {
    @Inject(method = "m_8119_", at = @At("RETURN"))
    private void folkways$refreshStock(CallbackInfo callback) {
        CartIntegration.stockTick((Entity) (Object) this);
    }
}
