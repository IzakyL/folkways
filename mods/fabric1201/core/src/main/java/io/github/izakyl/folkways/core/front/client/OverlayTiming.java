package io.github.izakyl.folkways.core.front.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import org.joml.Matrix4f;

final class OverlayTiming {
    private OverlayTiming() {
    }

    static float partialTick(WorldRenderContext context) {
        return context.tickDelta();
    }

    static Matrix4f view(WorldRenderContext context) {
        return context.matrixStack().last().pose();
    }
}
