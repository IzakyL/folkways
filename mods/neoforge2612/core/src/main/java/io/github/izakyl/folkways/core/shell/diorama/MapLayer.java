package io.github.izakyl.folkways.core.shell.diorama;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.diorama.api.MapView;
import dev.diorama.api.ViewPlace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.ARGB;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

final class MapLayer {
    void draw(GuiGraphicsExtractor graphics, MapView map, ViewPlace place, float alpha, float partialTick) {
        graphics.nextStratum();
        if (alpha >= .999F) {
            map.render(graphics, place, partialTick);
        } else {
            // GUI commands are extracted before rendering. Fade the map and its markers without
            // changing the shader state of the rest of the HUD.
            var minecraft = Minecraft.getInstance();
            var output = minecraft.gameRenderer.getGameRenderState().guiRenderState;
            var layer = new GuiRenderState();
            var overlay = new GuiGraphicsExtractor(minecraft, layer, 0, 0);
            overlay.pose().set(graphics.pose());
            if (map.render(overlay, place, partialTick)) {
                layer.forEachElement(element -> output.addGuiElement(new Faded(element, alpha)),
                    GuiRenderState.TraverseRange.ALL);
                layer.forEachText(text -> output.addText(new GuiTextRenderState(text.font, text.text, text.pose,
                    text.x, text.y, ARGB.multiplyAlpha(text.color, alpha),
                    ARGB.multiplyAlpha(text.backgroundColor, alpha), text.dropShadow, false, text.scissor)));
            }
        }
        graphics.nextStratum();
    }

    private record Faded(GuiElementRenderState element, float alpha) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            element.buildVertices(new VertexConsumerWrapper(consumer) {
                @Override
                public VertexConsumer setColor(int color) {
                    return super.setColor(ARGB.multiplyAlpha(color, alpha));
                }

                @Override
                public VertexConsumer setColor(int red, int green, int blue, int opacity) {
                    return super.setColor(red, green, blue, Math.round(opacity * alpha));
                }
            });
        }

        @Override
        public RenderPipeline pipeline() {
            return element.pipeline();
        }

        @Override
        public TextureSetup textureSetup() {
            return element.textureSetup();
        }

        @Override
        public ScreenRectangle scissorArea() {
            return element.scissorArea();
        }

        @Override
        public ScreenRectangle bounds() {
            return element.bounds();
        }
    }
}
