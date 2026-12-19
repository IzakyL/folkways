package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

final class CastVertices {
    private CastVertices() {
    }

    static void point(VertexConsumer line, PoseStack.Pose pose, Vector3f at, Vector3f normal) {
        line.addVertex(pose, at.x, at.y, at.z).setColor(0xFF202020)
            .setNormal(pose, normal.x, normal.y, normal.z);
    }

    static void corner(VertexConsumer buffer, PoseStack.Pose pose, int light, float x, int y,
            int u, int v) {
        buffer.addVertex(pose, x - 0.5F, y - 0.5F, 0.0F)
            .setColor(-1)
            .setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light)
            .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}
