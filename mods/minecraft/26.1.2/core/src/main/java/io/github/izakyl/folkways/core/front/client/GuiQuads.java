package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/** Flat coloured quads between pixels of the GUI, four vertices each. */
final class GuiQuads extends QuadBatch implements GuiElementRenderState {
    private final GuiGraphicsExtractor graphics;

    GuiQuads(GuiGraphicsExtractor graphics) {
        super(graphics.pose(), graphics.peekScissorStack());
        this.graphics = graphics;
    }

    void draw() {
        graphics.submitGuiElementRenderState(this);
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }
}
