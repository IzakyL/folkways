package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.front.api.ui.ForwardingVertices;

record Fading(VertexConsumer delegate, int alpha) implements ForwardingVertices {

    @Override
    public VertexConsumer setColor(int argb) {
        delegate.setColor((argb & 0xffffff) | (((argb >>> 24) * alpha / 255) << 24));
        return this;
    }
}
