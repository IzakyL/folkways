package io.github.izakyl.folkways.airline;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

final class MapVertices extends MapBatch implements GuiElementRenderState {
    MapVertices(GuiGraphicsExtractor graphics) {
        super(graphics.pose(), graphics.peekScissorStack());
    }

    void submit(GuiGraphicsExtractor graphics) {
        graphics.submitGuiElementRenderState(this);
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }
}
