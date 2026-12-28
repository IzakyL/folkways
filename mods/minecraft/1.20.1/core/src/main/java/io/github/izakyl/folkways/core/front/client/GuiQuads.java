package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Flat coloured quads between pixels of the GUI, four vertices each. */
final class GuiQuads {
    private final VertexConsumer buffer;
    private final Matrix4f pose;

    GuiQuads(GuiGraphics graphics) {
        buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        pose = graphics.pose().last().pose();
    }

    void vertex(float x, float y, int color) {
        buffer.vertex(pose, x, y, 0).color(color).endVertex();
    }

    /** The GUI's own batch draws them. */
    void draw() {
    }
}
