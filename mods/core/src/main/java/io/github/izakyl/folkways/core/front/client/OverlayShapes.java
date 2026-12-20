package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Flat GUI shapes with a one-screen-pixel transition to transparent along their edges. */
public final class OverlayShapes {
    private static final float[] DIAMOND = perimeter(4);
    private static final float[] CIRCLE = perimeter(24);

    private OverlayShapes() {
    }

    private static float halfPixel(GuiGraphics graphics) {
        Matrix4f pose = graphics.pose().last().pose();
        double scale = Math.hypot(pose.m00(), pose.m01());
        return (float) (.5 / (Minecraft.getInstance().getWindow().getGuiScale() * scale));
    }

    public static void line(GuiGraphics graphics, double x1, double y1, double x2, double y2, float width, int color) {
        double length = Math.hypot(x2 - x1, y2 - y1);
        if (length == 0 || !Double.isFinite(length)) {
            return;
        }
        float dx = (float) ((x2 - x1) / length);
        float dy = (float) ((y2 - y1) / length);
        float radius = width / 2;
        float fade = Math.min(radius, halfPixel(graphics));
        // Extend the ends so successive legs meet even at a bend.
        float ax = (float) x1 - dx * radius;
        float ay = (float) y1 - dy * radius;
        float bx = (float) x2 + dx * radius;
        float by = (float) y2 + dy * radius;
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = graphics.pose().last().pose();
        int clear = color & 0xFFFFFF;
        float inner = radius - fade;
        float outer = radius + fade;
        Stroke stroke = new Stroke(buffer, pose, ax, ay, bx, by, -dy, dx);
        stroke.strip(-outer, -inner, clear, color);
        if (inner > 0) {
            stroke.strip(-inner, inner, color, color);
        }
        stroke.strip(inner, outer, color, clear);
    }

    private record Stroke(VertexConsumer buffer, Matrix4f pose, float ax, float ay, float bx, float by,
                          float nx, float ny) {
        void strip(float low, float high, int lowColor, int highColor) {
            buffer.addVertex(pose, ax + nx * low, ay + ny * low, 0).setColor(lowColor);
            buffer.addVertex(pose, ax + nx * high, ay + ny * high, 0).setColor(highColor);
            buffer.addVertex(pose, bx + nx * high, by + ny * high, 0).setColor(highColor);
            buffer.addVertex(pose, bx + nx * low, by + ny * low, 0).setColor(lowColor);
        }
    }

    static void diamond(GuiGraphics graphics, float x, float y, float radius, int color) {
        polygon(graphics, x, y, radius, (float) Math.sqrt(2), DIAMOND, color);
    }

    static void dot(GuiGraphics graphics, float x, float y, float radius, int color) {
        polygon(graphics, x, y, radius, 1, CIRCLE, color);
    }

    static void arrow(GuiGraphics graphics, float x, float y, ControlMarks.Side side, float radius, int color) {
        int dx = switch (side) {
            case LEFT -> -1;
            case RIGHT -> 1;
            default -> 0;
        };
        int dy = switch (side) {
            case TOP -> -1;
            case BOTTOM -> 1;
            default -> 0;
        };
        // Scale about the triangle's incentre so the base and both slopes get the same soft edge.
        float inset = (float) (Math.sqrt(2) - 1);
        float cx = inset * dx;
        float cy = inset * dy;
        float[] triangle = {dx - cx, dy - cy, dy - cx, -dx - cy, -dy - cx, dx - cy};
        polygon(graphics, x + radius * cx, y + radius * cy, radius, 1 / inset, triangle, color);
    }

    private static float[] perimeter(int sides) {
        float[] points = new float[2 * sides];
        for (int i = 0; i < sides; i++) {
            double angle = -2 * Math.PI * i / sides;
            points[2 * i] = (float) Math.cos(angle);
            points[2 * i + 1] = (float) Math.sin(angle);
        }
        return points;
    }

    // A fan for the face, then a narrow strip along each side. Repeat the centre to fit the GUI's quad format.
    private static void polygon(GuiGraphics graphics, float x, float y, float radius, float cornerScale,
                                float[] points, int color) {
        float fade = Math.min(radius, halfPixel(graphics) * cornerScale);
        float inner = radius - fade;
        float outer = radius + fade;
        int clear = color & 0xFFFFFF;
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = graphics.pose().last().pose();
        for (int i = 0; i < points.length; i += 2) {
            int next = (i + 2) % points.length;
            float ax = x + inner * points[i];
            float ay = y + inner * points[i + 1];
            float bx = x + inner * points[next];
            float by = y + inner * points[next + 1];
            buffer.addVertex(pose, x, y, 0).setColor(color);
            buffer.addVertex(pose, ax, ay, 0).setColor(color);
            buffer.addVertex(pose, bx, by, 0).setColor(color);
            buffer.addVertex(pose, x, y, 0).setColor(color);

            buffer.addVertex(pose, ax, ay, 0).setColor(color);
            buffer.addVertex(pose, x + outer * points[i], y + outer * points[i + 1], 0).setColor(clear);
            buffer.addVertex(pose, x + outer * points[next], y + outer * points[next + 1], 0).setColor(clear);
            buffer.addVertex(pose, bx, by, 0).setColor(color);
        }
    }
}
