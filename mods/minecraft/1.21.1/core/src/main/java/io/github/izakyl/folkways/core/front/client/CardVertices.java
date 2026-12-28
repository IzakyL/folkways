package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

final class CardVertices {
    private CardVertices() {
    }

    static void background(VertexConsumer vertices, Matrix4f matrix, float x, float y, int color) {
        vertices.addVertex(matrix, x, y, 0.0F).setColor(color).setLight(LightTexture.FULL_BRIGHT);
    }

    static void sprite(Minecraft minecraft, MultiBufferSource buffers, Matrix4f matrix,
            ResourceLocation id, float x0, float y0, float x1, float y1, int color) {
        TextureAtlasSprite sprite = minecraft.getGuiSprites().getSprite(id);
        VertexConsumer icons = buffers.getBuffer(RenderType.textPolygonOffset(sprite.atlasLocation()));
        icons.addVertex(matrix, x0, y0, 0.0F).setColor(color).setUv(sprite.getU0(), sprite.getV0())
            .setLight(LightTexture.FULL_BRIGHT);
        icons.addVertex(matrix, x0, y1, 0.0F).setColor(color).setUv(sprite.getU0(), sprite.getV1())
            .setLight(LightTexture.FULL_BRIGHT);
        icons.addVertex(matrix, x1, y1, 0.0F).setColor(color).setUv(sprite.getU1(), sprite.getV1())
            .setLight(LightTexture.FULL_BRIGHT);
        icons.addVertex(matrix, x1, y0, 0.0F).setColor(color).setUv(sprite.getU1(), sprite.getV0())
            .setLight(LightTexture.FULL_BRIGHT);
    }
}
