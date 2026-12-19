package io.github.izakyl.folkways.airline;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

final class MapVertices {
    private MapVertices() {
    }

    static void emit(VertexConsumer buffer, Matrix4f pose, float x, float y, int color) {
        buffer.vertex(pose, x, y, 0).color(color).endVertex();
    }
}
