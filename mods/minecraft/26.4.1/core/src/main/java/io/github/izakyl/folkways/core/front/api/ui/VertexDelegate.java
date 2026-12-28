package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

public interface VertexDelegate extends VertexConsumer {
    VertexConsumer delegate();

    @Override
    default VertexConsumer setColor(int red, int green, int blue, int opacity) {
        return setColor(opacity << 24 | red << 16 | green << 8 | blue);
    }

    @Override
    default VertexConsumer setUv3(float u, float v) {
        delegate().setUv3(u, v);
        return this;
    }
}
