package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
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

    // Fabric renames a method to the game's name only where its class names the interface, so none may be left to the
    // parent, which 26.x shares.
    @Override
    public void buildVertices(VertexConsumer buffer) {
        super.buildVertices(buffer);
    }

    @Override
    public TextureSetup textureSetup() {
        return super.textureSetup();
    }

    @Override
    public ScreenRectangle scissorArea() {
        return super.scissorArea();
    }

    @Override
    public ScreenRectangle bounds() {
        return super.bounds();
    }
}
