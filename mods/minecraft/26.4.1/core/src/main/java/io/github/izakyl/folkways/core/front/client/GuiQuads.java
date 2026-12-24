package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/** Flat coloured quads between pixels of the GUI, four vertices each. */
final class GuiQuads extends QuadBatch implements GuiElementRenderState {
    private final GuiGraphicsExtractor graphics;

    GuiQuads(GuiGraphicsExtractor graphics) {
        super(graphics.pose(), graphics.scissorStack.peek());
        this.graphics = graphics;
    }

    void draw() {
        graphics.guiRenderState.addGuiElement(this);
    }

    @Override
    public GuiPipeline pipeline() {
        return GuiPipeline.DEFAULT;
    }
}
