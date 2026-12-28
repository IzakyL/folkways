package io.github.izakyl.folkways.airline;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

final class MapVertices {
    private final Matrix4f pose;
    private final VertexConsumer buffer;

    MapVertices(GuiGraphics graphics) {
        pose = graphics.pose().last().pose();
        buffer = graphics.bufferSource().getBuffer(RenderType.gui());
    }

    void submit(GuiGraphics graphics) {
        graphics.flush();
    }

    void emit(float x, float y, int color) {
        buffer.vertex(pose, x, y, 0).color(color).endVertex();
    }
}
