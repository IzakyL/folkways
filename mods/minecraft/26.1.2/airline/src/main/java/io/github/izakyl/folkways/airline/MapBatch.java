package io.github.izakyl.folkways.airline;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;

abstract class MapBatch {
    private record Vertex(float x, float y, int color) {}

    private final List<Vertex> vertices = new ArrayList<>();
    private final Matrix3x2f pose;
    private final ScreenRectangle clip;

    MapBatch(Matrix3x2f pose, ScreenRectangle clip) {
        this.pose = new Matrix3x2f(pose);
        this.clip = clip;
    }

    void emit(float x, float y, int color) {
        vertices.add(new Vertex(x, y, color));
    }

    public void buildVertices(VertexConsumer buffer) {
        for (Vertex vertex : vertices) {
            buffer.addVertexWith2DPose(pose, vertex.x(), vertex.y()).setColor(vertex.color());
        }
    }

    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    public ScreenRectangle scissorArea() {
        return clip;
    }

    public ScreenRectangle bounds() {
        return clip;
    }
}
