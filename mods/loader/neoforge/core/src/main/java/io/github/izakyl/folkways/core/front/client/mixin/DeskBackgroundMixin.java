package io.github.izakyl.folkways.core.front.client.mixin;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class DeskBackgroundMixin {

    @Inject(method = "renderTransparentBackground", at = @At("HEAD"), cancellable = true)
    private void folkways$keepWorldVisible(GuiGraphics graphics, CallbackInfo ci) {
        // Only Folkways' desk windows supply their own plate. Ordinary inventories keep the vanilla backdrop.
        if (DeskTextures.isDesk(ModularUI.of((Screen) (Object) this))) {
            ci.cancel();
        }
    }
}
