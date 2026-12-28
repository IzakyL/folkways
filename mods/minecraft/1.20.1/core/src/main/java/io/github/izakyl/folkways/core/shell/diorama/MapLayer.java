package io.github.izakyl.folkways.core.shell.diorama;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.diorama.api.MapView;
import dev.diorama.api.ViewPlace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;

final class MapLayer {
    private TextureTarget target;

    void draw(GuiGraphics graphics, MapView map, ViewPlace place, float alpha, float partialTick) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        graphics.flush();
        if (alpha >= .999F) {
            map.render(graphics, place, partialTick);
            graphics.flush();
            return;
        }

        var main = Minecraft.getInstance().getMainRenderTarget();
        if (target == null) {
            target = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 0);
        } else if (target.width != main.width || target.height != main.height) {
            target.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        boolean rendered;
        try {
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            rendered = map.render(graphics, place, partialTick);
            graphics.flush();
        } finally {
            main.bindWrite(true);
        }
        if (!rendered) {
            return;
        }

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        var matrix = graphics.pose().last().pose();
        var buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        // Framebuffer textures have their origin at the bottom left, unlike GUI coordinates.
        buffer.vertex(matrix, 0, 0, 0).uv(0, 1).endVertex();
        buffer.vertex(matrix, 0, height, 0).uv(0, 0).endVertex();
        buffer.vertex(matrix, width, height, 0).uv(1, 0).endVertex();
        buffer.vertex(matrix, width, 0, 0).uv(1, 1).endVertex();
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
    }
}
