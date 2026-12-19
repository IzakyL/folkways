package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

public record OverlayVertices(VertexConsumer delegate, float alpha, float lineWidth) implements VertexConsumer {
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

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        delegate.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int opacity) {
        int color = ModeOverlays.tint(opacity << 24 | red << 16 | green << 8 | blue, alpha);
        delegate.setColor((color >> 16) & 255, (color >> 8) & 255, color & 255, color >>> 24);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        delegate.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        delegate.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        delegate.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        delegate.setNormal(x, y, z);
        return this;
    }
}
