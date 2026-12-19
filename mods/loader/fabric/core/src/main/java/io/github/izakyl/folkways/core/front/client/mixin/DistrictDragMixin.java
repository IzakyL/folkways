package io.github.izakyl.folkways.core.front.client.mixin;

import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Fabric exposes presses and releases, but no matching drag callback on these versions.
@Mixin(targets = "io.github.izakyl.folkways.core.front.client.OverheadScreen")
abstract class DistrictDragMixin {
    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void folkways$dragDistrict(double x, double y, int button, double dx, double dy,
            CallbackInfoReturnable<Boolean> callback) {
        if (DistrictClient.dragged((Screen) (Object) this, x, y, button, dx, dy)) {
            callback.setReturnValue(true);
        }
    }
}
