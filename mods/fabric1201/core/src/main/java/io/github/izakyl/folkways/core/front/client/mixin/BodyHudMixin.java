package io.github.izakyl.folkways.core.front.client.mixin;

import io.github.izakyl.folkways.core.front.client.Overhead;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class BodyHudMixin {
    @Inject(method = {"renderCrosshair", "renderHotbar", "renderPlayerHealth", "renderVehicleHealth",
        "renderJumpMeter", "renderExperienceBar", "renderSelectedItemName"}, at = @At("HEAD"), cancellable = true)
    private void folkways$hideBody(CallbackInfo callback) {
        if (Overhead.on()) {
            callback.cancel();
        }
    }
}
