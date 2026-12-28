package io.github.izakyl.folkways.core.shell.diorama;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.diorama.api.MapView;
import dev.diorama.api.ViewPlace;
import io.github.izakyl.folkways.core.front.api.ui.ForwardingVertices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import net.minecraft.util.ARGB;

final class MapLayer {
    void draw(GuiGraphics graphics, MapView map, ViewPlace place, float alpha, float partialTick) {
        graphics.nextStratum();
        if (alpha >= .999F) {
            map.render(graphics, place, partialTick);
        } else {
            // GUI commands are extracted before rendering. Fade the map and its markers without
            // changing the shader state of the rest of the HUD.
            var minecraft = Minecraft.getInstance();
            var output = graphics.guiRenderState;
            var layer = new GuiRenderState();
            var overlay = new GuiGraphics(minecraft, layer, 0, 0);
            overlay.pose().set(graphics.pose());
            if (map.render(overlay, place, partialTick)) {
                layer.forEachElement(element -> output.submitGuiElement(new Faded(element, alpha)),
                    GuiRenderState.TraverseRange.ALL);
                layer.forEachText(text -> output.submitText(new GuiTextRenderState(text.font, text.text, text.pose,
                    text.x, text.y, ARGB.multiplyAlpha(text.color, alpha),
                    ARGB.multiplyAlpha(text.backgroundColor, alpha), text.dropShadow, false, text.scissor)));
            }
        }
        graphics.nextStratum();
    }

    private record Faded(GuiElementRenderState element, float alpha) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            element.buildVertices(new ForwardingVertices() {
                @Override
                public VertexConsumer delegate() {
                    return consumer;
                }

                @Override
                public VertexConsumer setColor(int color) {
                    consumer.setColor(ARGB.multiplyAlpha(color, alpha));
                    return this;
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
