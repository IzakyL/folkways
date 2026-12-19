package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

// Forge's vertex consumers close a vertex explicitly and can inherit a colour between vertices.
interface OverlayVertices extends VertexConsumer {
    VertexConsumer delegate();

    float alpha();

    @Override
    default void endVertex() {
        delegate().endVertex();
    }

    @Override
    default void defaultColor(int red, int green, int blue, int opacity) {
        int color = ModeOverlays.tint(opacity << 24 | red << 16 | green << 8 | blue, alpha());
        delegate().defaultColor(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24);
    }

    @Override
    default void unsetDefaultColor() {
        delegate().unsetDefaultColor();
    }
}
