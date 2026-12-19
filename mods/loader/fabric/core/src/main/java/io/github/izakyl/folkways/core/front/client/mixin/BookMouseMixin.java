package io.github.izakyl.folkways.core.front.client.mixin;

import io.github.izakyl.folkways.core.front.client.FolkwaysClientGameEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class BookMouseMixin {
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void folkways$click(long window, int button, int action, int modifiers, CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow()
                && FolkwaysClientGameEvents.mouseButton(button, action)) {
            callback.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void folkways$scroll(long window, double x, double y, CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow() && FolkwaysClientGameEvents.mouseScroll(y)) {
            callback.cancel();
        }
    }
}
