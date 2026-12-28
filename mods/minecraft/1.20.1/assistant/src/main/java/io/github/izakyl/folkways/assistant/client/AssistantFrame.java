package io.github.izakyl.folkways.assistant.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

record AssistantFrame(float partial) {

    void render(Minecraft minecraft) {
        minecraft.gameRenderer.renderLevel(partial, System.nanoTime(), new PoseStack());
    }

    /** The workers free to build terrain, or -1 while sections still wait for one or for their upload. */
    static int idleBuilders(Minecraft minecraft) {
        var renderer = minecraft.levelRenderer;
        return renderer.hasRenderedAllChunks() ? renderer.getChunkRenderDispatcher().getFreeBufferCount() : -1;
    }

    static ClipContext cameraClip(Vec3 edge, Vec3 ideal) {
        return new ClipContext(edge, ideal, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, null);
    }

    static void vertex(VertexConsumer lines, PoseStack.Pose pose, Vec3 end, Vec3 along, float length,
            float[] color, float alpha) {
        lines.vertex(pose.pose(), (float) end.x, (float) end.y, (float) end.z)
                .color(color[0], color[1], color[2], alpha)
                .normal(pose.normal(), (float) along.x / length, (float) along.y / length, (float) along.z / length)
                .endVertex();
    }
}
