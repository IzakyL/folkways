package io.github.izakyl.folkways.assistant.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;

final class CaptureCamera {
    private CaptureCamera() {
    }

    // GameRenderer.render normally uploads the camera origin after updating its rotation.
    // Direct renderLevel calls need both steps or terrain still occludes ghosts from the player's position.
    static void update(Minecraft minecraft, DeltaTracker delta) {
        var renderer = minecraft.gameRenderer;
        renderer.updateCamera(delta);
        var window = minecraft.getWindow();
        var options = minecraft.options;
        renderer.getGlobalSettingsUniform().update(window.getWidth(), window.getHeight(),
            options.glintStrength().get(), minecraft.level == null ? 0L : minecraft.level.getGameTime(), delta,
            options.getMenuBackgroundBlurriness(), renderer.getMainCamera(),
            options.textureFiltering().get() == TextureFilteringMethod.RGSS);
    }
}
