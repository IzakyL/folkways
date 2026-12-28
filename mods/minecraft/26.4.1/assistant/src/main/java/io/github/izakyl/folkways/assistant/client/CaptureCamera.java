package io.github.izakyl.folkways.assistant.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;

final class CaptureCamera {
    private CaptureCamera() {
    }

    // Direct renderLevel calls skip the global camera upload normally performed by GameRenderer.render.
    static void update(Minecraft minecraft, DeltaTracker delta) {
        var renderer = minecraft.gameRenderer;
        renderer.update(delta);
        renderer.extract(delta, true);
        var state = renderer.gameRenderState();
        var window = state.windowRenderState;
        var options = state.optionsRenderState;
        var level = state.levelRenderState;
        renderer.globalSettingsUniform.update(window.width, window.height, options.glintStrength,
            level.gameTime, level.worldPartialTicks, options.menuBackgroundBlurriness, level.cameraRenderState.pos,
            options.textureFiltering == TextureFilteringMethod.RGSS);
    }
}
