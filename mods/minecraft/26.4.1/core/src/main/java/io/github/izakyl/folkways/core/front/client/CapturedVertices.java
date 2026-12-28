package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.ARGB;

/** A submit may outlive its source pose and the tick which produced it. Only store vertex values. */
final class CapturedVertices implements VertexConsumer {
    private static final int UV = 1;
    private static final int OVERLAY = 2;
    private static final int LIGHT = 4;
    private static final int GLINT = 8;
    private static final int NORMAL = 16;
    private static final int WIDTH = 32;
    private final List<Vertex> vertices = new ArrayList<>();
    private Vertex last;

    private static final class Vertex {
        float x, y, z;
        int color = -1;
        int attributes;
        float u, v, s, t;
        int overlayU, overlayV, lightU, lightV;
        float nx, ny, nz, width;
    }

    boolean isEmpty() {
        return vertices.isEmpty();
    }

    void emit(PoseStack.Pose pose, VertexConsumer target) {
        for (Vertex vertex : vertices) {
            target.addVertex(pose, vertex.x, vertex.y, vertex.z).setColor(vertex.color);
            int mask = vertex.attributes;
            if ((mask & UV) != 0) target.setUv(vertex.u, vertex.v);
            if ((mask & OVERLAY) != 0) target.setUv1(vertex.overlayU, vertex.overlayV);
            if ((mask & LIGHT) != 0) target.setUv2(vertex.lightU, vertex.lightV);
            if ((mask & GLINT) != 0) target.setUv3(vertex.s, vertex.t);
            if ((mask & NORMAL) != 0) target.setNormal(pose, vertex.nx, vertex.ny, vertex.nz);
            if ((mask & WIDTH) != 0) target.setLineWidth(vertex.width);
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        last = new Vertex();
        last.x = x;
        last.y = y;
        last.z = z;
        vertices.add(last);
        return this;
    }

    @Override
    public VertexConsumer setColor(int color) {
        last.color = color;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return setColor(ARGB.color(alpha, red, green, blue));
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        last.attributes |= UV;
        last.u = u;
        last.v = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        last.attributes |= OVERLAY;
        last.overlayU = u;
        last.overlayV = v;
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        last.attributes |= LIGHT;
        last.lightU = u;
        last.lightV = v;
        return this;
    }

    @Override
    public VertexConsumer setUv3(float u, float v) {
        last.attributes |= GLINT;
        last.s = u;
        last.t = v;
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        last.attributes |= NORMAL;
        last.nx = x;
        last.ny = y;
        last.nz = z;
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        last.attributes |= WIDTH;
        last.width = width;
        return this;
    }
}
