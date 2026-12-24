package io.github.izakyl.folkways.vanilla.droppod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;

/** Two outward-facing labels, in the pod model's block-corner coordinates. */
final class PodLabel {
    private PodLabel() {
    }

    static void draw(PodBlock.Kind kind, String cargo, PoseStack pose, MultiBufferSource buffers,
                     int light, int overlay) {
        if (kind != PodBlock.Kind.EMPLACEMENT || cargo.isEmpty()) return;
        var icon = LiberatePayload.icon(cargo);
        if (icon.isEmpty()) return;
        var sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(icon.get());
        if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) return;
        VertexConsumer vertices = buffers.getBuffer(Sheets.cutoutBlockSheet());
        // Viewed from the north, larger model X is on the left; reverse it on the south face.
        for (int normal : new int[]{-1, 1}) {
            float left = normal < 0 ? 12 / 16f : 4 / 16f;
            float right = 1 - left;
            float z = normal < 0 ? -2 / 16f - .001f : 18 / 16f + .001f;
            vertex(vertices, pose.last(), left, 18 / 16f, z, sprite.getU0(), sprite.getV1(), light, overlay, normal);
            vertex(vertices, pose.last(), right, 18 / 16f, z, sprite.getU1(), sprite.getV1(), light, overlay, normal);
            vertex(vertices, pose.last(), right, 26 / 16f, z, sprite.getU1(), sprite.getV0(), light, overlay, normal);
            vertex(vertices, pose.last(), left, 26 / 16f, z, sprite.getU0(), sprite.getV0(), light, overlay, normal);
        }
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int light, int overlay, int normal) {
        vertices.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
            .setOverlay(overlay).setLight(light).setNormal(pose, 0, 0, normal);
    }
}
