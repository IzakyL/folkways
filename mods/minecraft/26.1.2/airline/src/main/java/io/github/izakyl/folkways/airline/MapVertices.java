package io.github.izakyl.folkways.airline;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

final class MapVertices implements GuiElementRenderState {
    private record Vertex(float x, float y, int color) {}

    private final List<Vertex> vertices = new ArrayList<>();
    private final Matrix3x2f pose;
    private final ScreenRectangle clip;

    MapVertices(GuiGraphicsExtractor graphics) {
        pose = new Matrix3x2f(graphics.pose());
        clip = graphics.peekScissorStack();
    }

    void emit(float x, float y, int color) {
        vertices.add(new Vertex(x, y, color));
    }

    void submit(GuiGraphicsExtractor graphics) {
        graphics.submitGuiElementRenderState(this);
    }

    @Override
    public void buildVertices(VertexConsumer buffer) {
        for (Vertex vertex : vertices) {
            buffer.addVertexWith2DPose(pose, vertex.x(), vertex.y()).setColor(vertex.color());
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    @Override
    public ScreenRectangle scissorArea() {
        return clip;
    }

    @Override
    public ScreenRectangle bounds() {
        return clip;
    }
}
