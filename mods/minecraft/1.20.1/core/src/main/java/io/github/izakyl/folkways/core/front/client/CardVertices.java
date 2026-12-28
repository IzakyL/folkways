package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

final class CardVertices {
    private CardVertices() {
    }

    static void background(VertexConsumer vertices, Matrix4f matrix, float x, float y, int color) {
        vertices.vertex(matrix, x, y, 0.0F).color(color).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    static void sprite(Minecraft minecraft, MultiBufferSource buffers, Matrix4f matrix,
            ResourceLocation id, float x0, float y0, float x1, float y1, int color) {
        var sprite = io.github.izakyl.folkways.core.front.api.ui.UiGlyphs.region(id);
        VertexConsumer icons = buffers.getBuffer(RenderType.textPolygonOffset(sprite.texture()));
        icons.vertex(matrix, x0, y0, 0.0F).color(color).uv(sprite.u0(), sprite.v0())
            .uv2(LightTexture.FULL_BRIGHT).endVertex();
        icons.vertex(matrix, x0, y1, 0.0F).color(color).uv(sprite.u0(), sprite.v1())
            .uv2(LightTexture.FULL_BRIGHT).endVertex();
        icons.vertex(matrix, x1, y1, 0.0F).color(color).uv(sprite.u1(), sprite.v1())
            .uv2(LightTexture.FULL_BRIGHT).endVertex();
        icons.vertex(matrix, x1, y0, 0.0F).color(color).uv(sprite.u1(), sprite.v0())
            .uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
