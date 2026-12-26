package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

public final class LineVertices {
    private LineVertices() {
    }

    public static void emit(VertexConsumer lines, PoseStack.Pose pose, Vec3 point, float[] rgb, float alpha,
                     float nx, float ny, float nz) {
        emit(lines, pose, (float) point.x, (float) point.y, (float) point.z, rgb, alpha, nx, ny, nz);
    }

    public static void emit(VertexConsumer lines, PoseStack.Pose pose, float x, float y, float z, float[] rgb, float alpha,
                     float nx, float ny, float nz) {
        lines.vertex(pose.pose(), x, y, z)
            .color(rgb[0], rgb[1], rgb[2], alpha)
            .normal(pose.normal(), nx, ny, nz).endVertex();
    }

    public static void face(PoseStack.Pose pose, VertexConsumer vertices,
            double x, double y, double z, float[] rgb, float alpha) {
        vertices.vertex(pose.pose(), (float) x, (float) y, (float) z).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
    }
}
