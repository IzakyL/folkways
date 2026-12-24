package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

/** Coloured quads the GUI draws once everything on screen is known. */
abstract class QuadBatch {
    private record Vertex(float x, float y, int color) {
    }

    private final List<Vertex> vertices = new ArrayList<>();
    private final Matrix3x2f pose;
    private final ScreenRectangle clip;

    QuadBatch(Matrix3x2f pose, ScreenRectangle clip) {
        this.pose = new Matrix3x2f(pose);
        this.clip = clip;
    }

    void vertex(float x, float y, int color) {
        Vector2f at = pose.transformPosition(x, y, new Vector2f());
        vertices.add(new Vertex(at.x, at.y, color));
    }

    public void buildVertices(VertexConsumer buffer) {
        for (Vertex vertex : vertices) {
            buffer.addVertex(vertex.x(), vertex.y(), 0).setColor(vertex.color());
        }
    }

    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    public ScreenRectangle scissorArea() {
        return clip;
    }

    /** What lies over or under it is told by this, so it is no larger than the quads; null when nothing shows. */
    public ScreenRectangle bounds() {
        if (vertices.isEmpty()) {
            return null;
        }
        float left = Float.POSITIVE_INFINITY;
        float top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        for (Vertex vertex : vertices) {
            left = Math.min(left, vertex.x());
            top = Math.min(top, vertex.y());
            right = Math.max(right, vertex.x());
            bottom = Math.max(bottom, vertex.y());
        }
        int x = (int) Math.floor(left);
        int y = (int) Math.floor(top);
        ScreenRectangle all = new ScreenRectangle(x, y, (int) Math.ceil(right) - x, (int) Math.ceil(bottom) - y);
        return clip == null ? all : clip.intersection(all);
    }
}
