package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

public record OverlayVertices(VertexConsumer delegate, float alpha, float lineWidth) implements ForwardingVertices {
    OverlayVertices(VertexConsumer delegate, float alpha) {
        this(delegate, alpha, 0f);
    }

    public static VertexConsumer width(VertexConsumer delegate, float width) {
        return new OverlayVertices(delegate, 1f, width);
    }

    @Override
    public VertexConsumer setColor(int color) {
        delegate.setColor(ModeOverlays.tint(color, alpha));
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        delegate.setLineWidth(lineWidth > 0 ? lineWidth : width);
        return this;
    }
}
