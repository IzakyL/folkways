package io.github.izakyl.folkways.core.front.client.mixin;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.UIElementClientAccess;
import io.github.izakyl.folkways.core.base.client.DeskRoot;
import java.util.List;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UIElementClientAccess.class, remap = false)
abstract class DeskAreasMixin {
    @Inject(method = "appendExtraAreas", at = @At("HEAD"), cancellable = true)
    private static void folkways$areas(UIElement element, List<Rect2i> areas, CallbackInfo callback) {
        if (element instanceof DeskRoot desk) {
            desk.appendExtraAreas(areas);
            callback.cancel();
        }
    }
}
