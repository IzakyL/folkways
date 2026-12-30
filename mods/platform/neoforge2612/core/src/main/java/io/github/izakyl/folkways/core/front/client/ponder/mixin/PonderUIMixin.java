package io.github.izakyl.folkways.core.front.client.ponder.mixin;

import io.github.izakyl.folkways.core.base.persist.upgrade.RawUpgrades;
import java.util.List;
import net.createmod.ponder.api.client.scene.PonderScene;
import net.createmod.ponder.impl.client.gui.PonderUI;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = PonderUI.class, remap = false)
public abstract class PonderUIMixin {

    @Shadow
    @Final
    private List<PonderScene> scenes;

    // Catnip extracts the back button after the scene. Keep it and the other controls above the ground.
    @Inject(method = "renderWidgets", at = @At("HEAD"))
    private void folkways$backAboveScene(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick,
            CallbackInfo ci) {
        if (!scenes.isEmpty() && RawUpgrades.ownNamespace(scenes.get(0).getNamespace())) {
            graphics.nextStratum();
        }
    }
}
