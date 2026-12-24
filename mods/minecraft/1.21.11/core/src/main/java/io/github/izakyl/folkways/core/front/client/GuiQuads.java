package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;

/** Flat coloured quads between pixels of the GUI, four vertices each. */
final class GuiQuads extends QuadBatch implements GuiElementRenderState {
    private final GuiGraphics graphics;

    GuiQuads(GuiGraphics graphics) {
        super(graphics.pose(), graphics.scissorStack.peek());
        this.graphics = graphics;
    }

    void draw() {
        graphics.guiRenderState.submitGuiElement(this);
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }
}
