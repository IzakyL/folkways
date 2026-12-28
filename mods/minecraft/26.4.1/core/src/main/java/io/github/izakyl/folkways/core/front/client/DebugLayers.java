package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

final class DebugLayers {
    static final RenderType FACE_FILL = RenderTypes.debugFilledBox();
    static final RenderType THIN = RenderTypes.linesTranslucent();
    static final RenderType THICK = RenderTypes.linesDepthBias();

    private DebugLayers() {
    }
}
