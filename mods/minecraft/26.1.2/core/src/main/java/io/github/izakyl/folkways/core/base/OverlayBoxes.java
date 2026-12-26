package io.github.izakyl.folkways.core.base;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;

/** Modern line buffers require an explicit width and filled boxes use independent quads. */
public final class OverlayBoxes {
    // Each bit selects a maximum coordinate: x=1, y=2, z=4. Wind each face outward.
    private static final int[] FACES = {
        0, 4, 6, 2,   1, 3, 7, 5,
        0, 1, 5, 4,   2, 6, 7, 3,
        0, 2, 3, 1,   4, 5, 7, 6
    };

    /** Optional render-thread observer for tools capturing the custom geometry outside vanilla's shape renderer. */
    @FunctionalInterface
    public interface Observer {
        void draw(boolean filled, PoseStack stack, double x0, double y0, double z0, double x1, double y1, double z1,
                  float red, float green, float blue, float alpha);
    }

    private static Observer observer;

    public static void observe(Observer next) {
        observer = next;
    }

    private OverlayBoxes() {
    }

    public static void fill(PoseStack stack, VertexConsumer vertices, double x0, double y0, double z0,
                            double x1, double y1, double z1, float red, float green, float blue, float alpha) {
        int color = ARGB.colorFromFloat(alpha, red, green, blue);
        if (observer != null) {
            observer.draw(true, stack, x0, y0, z0, x1, y1, z1, red, green, blue, alpha);
        }
        for (int corner : FACES) {
            vertices.addVertex(stack.last(),
                (float) ((corner & 1) == 0 ? x0 : x1),
                (float) ((corner & 2) == 0 ? y0 : y1),
                (float) ((corner & 4) == 0 ? z0 : z1)).setColor(color);
        }
    }

    public static void outline(PoseStack stack, VertexConsumer vertices, AABB box,
                               float red, float green, float blue, float alpha) {
        int color = ARGB.colorFromFloat(alpha, red, green, blue);
        if (observer != null) {
            observer.draw(false, stack, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                red, green, blue, alpha);
        }
        // Emit the positive edges from each corner exactly once.
        for (int corner = 0; corner < 8; corner++) {
            float x = (float) ((corner & 1) == 0 ? box.minX : box.maxX);
            float y = (float) ((corner & 2) == 0 ? box.minY : box.maxY);
            float z = (float) ((corner & 4) == 0 ? box.minZ : box.maxZ);
            if ((corner & 1) == 0) {
                edge(stack.last(), vertices, color, x, y, z, (float) box.maxX, y, z, 1, 0, 0);
            }
            if ((corner & 2) == 0) {
                edge(stack.last(), vertices, color, x, y, z, x, (float) box.maxY, z, 0, 1, 0);
            }
            if ((corner & 4) == 0) {
                edge(stack.last(), vertices, color, x, y, z, x, y, (float) box.maxZ, 0, 0, 1);
            }
        }
    }

    private static void edge(PoseStack.Pose pose, VertexConsumer vertices, int color,
                             float x, float y, float z, float endX, float endY, float endZ,
                             float dx, float dy, float dz) {
        vertices.addVertex(pose, x, y, z).setColor(color).setNormal(pose, dx, dy, dz).setLineWidth(1);
        vertices.addVertex(pose, endX, endY, endZ).setColor(color).setNormal(pose, dx, dy, dz).setLineWidth(1);
    }
}
