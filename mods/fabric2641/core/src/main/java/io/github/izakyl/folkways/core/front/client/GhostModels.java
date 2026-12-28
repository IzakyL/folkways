package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.BlockQuadOutput;

final class GhostModels extends GhostGeometry {
    @Override
    BlockQuadOutput output(PoseStack pose, VertexConsumer vertices) {
        return (x, y, z, quad, instance) -> {
            pose.pushPose();
            try {
                pose.translate(x, y, z);
                vertices.putBakedQuad(pose.last(), quad, instance);
            } finally {
                pose.popPose();
            }
        };
    }
}
