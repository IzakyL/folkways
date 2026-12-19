package io.github.izakyl.folkways.airline;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.render.state.GuiElementRenderState;

final class MapVertices extends MapBatch implements GuiElementRenderState {
    MapVertices(GuiGraphics graphics) {
        super(graphics.pose(), graphics.scissorStack.peek());
    }

    void submit(GuiGraphics graphics) {
        graphics.guiRenderState.submitGuiElement(this);
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }
}
