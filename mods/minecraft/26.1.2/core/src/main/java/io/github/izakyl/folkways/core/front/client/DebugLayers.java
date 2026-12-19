package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

final class DebugLayers {
    static final RenderType FACE_FILL = RenderTypes.debugFilledBox();
    static final RenderType THIN = RenderTypes.linesTranslucent();
    static final RenderType THICK = RenderType.create("folkways_debug_thick",
        RenderSetup.builder(RenderPipelines.LINES_TRANSLUCENT)
            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
            .createRenderSetup());

    private DebugLayers() {
    }
}
