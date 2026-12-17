package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;

final class Fading extends VertexConsumerWrapper {
    private final int alpha;

    Fading(VertexConsumer delegate, int alpha) {
        super(delegate);
        this.alpha = alpha;
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int opacity) {
        return super.color(red, green, blue, opacity * alpha / 255);
    }
}
