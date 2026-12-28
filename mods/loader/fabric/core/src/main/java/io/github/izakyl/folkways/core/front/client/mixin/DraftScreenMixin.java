package io.github.izakyl.folkways.core.front.client.mixin;

import io.github.izakyl.folkways.core.front.client.FolkwaysClientGameEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class DraftScreenMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void folkways$leaveDraft(Screen screen, CallbackInfo callback) {
        if (FolkwaysClientGameEvents.dropBeforePause(screen)) {
            callback.cancel();
        }
    }
}
