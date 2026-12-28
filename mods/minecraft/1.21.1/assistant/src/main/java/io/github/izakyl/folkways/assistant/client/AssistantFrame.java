package io.github.izakyl.folkways.assistant.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

record AssistantFrame(DeltaTracker delta) {

    float partial() {
        return delta.getGameTimeDeltaPartialTick(true);
    }

    void render(Minecraft minecraft) {
        minecraft.gameRenderer.renderLevel(delta);
    }

    /** The workers free to build terrain, or -1 while sections still wait for one or for their upload. */
    static int idleBuilders(Minecraft minecraft) {
        var renderer = minecraft.levelRenderer;
        return renderer.hasRenderedAllSections() ? renderer.getSectionRenderDispatcher().getFreeBufferCount() : -1;
    }

    static ClipContext cameraClip(Vec3 edge, Vec3 ideal) {
        return new ClipContext(edge, ideal, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty());
    }

    static void vertex(VertexConsumer lines, PoseStack.Pose pose, Vec3 end, Vec3 along, float length,
            float[] color, float alpha) {
        lines.addVertex(pose, (float) end.x, (float) end.y, (float) end.z)
                .setColor(color[0], color[1], color[2], alpha)
                .setNormal(pose, (float) along.x / length, (float) along.y / length, (float) along.z / length);
    }
}
