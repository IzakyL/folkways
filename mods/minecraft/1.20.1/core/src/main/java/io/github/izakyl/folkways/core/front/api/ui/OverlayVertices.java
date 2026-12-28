package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

record OverlayVertices(VertexConsumer delegate, float alpha) implements VertexConsumer {
    @Override
    public VertexConsumer vertex(double x, double y, double z) {
        delegate.vertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int opacity) {
        int color = ModeOverlays.tint(opacity << 24 | red << 16 | green << 8 | blue, alpha);
        delegate.color((color >> 16) & 255, (color >> 8) & 255, color & 255, color >>> 24);
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        delegate.uv(u, v);
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        delegate.overlayCoords(u, v);
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        delegate.uv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        delegate.normal(x, y, z);
        return this;
    }

    @Override
    public void endVertex() {
        delegate.endVertex();
    }

    @Override
    public void defaultColor(int red, int green, int blue, int opacity) {
        int color = ModeOverlays.tint(opacity << 24 | red << 16 | green << 8 | blue, alpha);
        delegate.defaultColor(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24);
    }

    @Override
    public void unsetDefaultColor() {
        delegate.unsetDefaultColor();
    }
}
