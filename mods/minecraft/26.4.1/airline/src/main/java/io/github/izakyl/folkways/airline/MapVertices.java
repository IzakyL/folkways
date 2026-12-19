package io.github.izakyl.folkways.airline;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

final class MapVertices extends MapBatch implements GuiElementRenderState {
    MapVertices(GuiGraphicsExtractor graphics) {
        super(graphics.pose(), graphics.scissorStack.peek());
    }

    void submit(GuiGraphicsExtractor graphics) {
        graphics.guiRenderState.addGuiElement(this);
    }

    @Override
    public GuiPipeline pipeline() {
        return GuiPipeline.DEFAULT;
    }
}
