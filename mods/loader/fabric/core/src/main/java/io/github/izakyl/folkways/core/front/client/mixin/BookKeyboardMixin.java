package io.github.izakyl.folkways.core.front.client.mixin;

import io.github.izakyl.folkways.core.front.client.FolkwaysClientGameEvents;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class BookKeyboardMixin {
    @Inject(method = "keyPress", at = @At("RETURN"))
    private void folkways$key(long window, int key, int scanCode, int action, int modifiers, CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow()) {
            FolkwaysClientGameEvents.onKey(key, scanCode, action);
        }
    }
}
