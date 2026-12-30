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
        renderer.update(delta, true);
        renderer.extract(delta, true);
        var state = renderer.getGameRenderState();
        var window = state.windowRenderState;
        var options = state.optionsRenderState;
        var level = state.levelRenderState;
        renderer.getGlobalSettingsUniform().update(window.width, window.height, options.glintStrength,
            minecraft.level == null ? 0L : minecraft.level.getGameTime(), delta, options.menuBackgroundBlurriness,
            level.cameraRenderState.pos, options.textureFiltering == TextureFilteringMethod.RGSS);
    }
}
