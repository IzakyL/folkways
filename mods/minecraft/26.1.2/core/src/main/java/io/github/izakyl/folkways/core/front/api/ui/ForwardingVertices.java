package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** Preserve the decorator when model vertices chain texture and normal attributes. */
public interface ForwardingVertices extends VertexDelegate {
    @Override
    default VertexConsumer addVertex(float x, float y, float z) {
        delegate().addVertex(x, y, z);
        return this;
    }

    @Override
    default VertexConsumer setUv(float u, float v) {
        delegate().setUv(u, v);
        return this;
    }

    @Override
    default VertexConsumer setUv1(int u, int v) {
        delegate().setUv1(u, v);
        return this;
    }

    @Override
    default VertexConsumer setUv2(int u, int v) {
        delegate().setUv2(u, v);
        return this;
    }

    @Override
    default VertexConsumer setNormal(float x, float y, float z) {
        delegate().setNormal(x, y, z);
        return this;
    }

    @Override
    default VertexConsumer setLineWidth(float width) {
        delegate().setLineWidth(width);
        return this;
    }
}
