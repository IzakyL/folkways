package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.BlockQuadOutput;

final class GhostModels extends GhostGeometry {
    @Override
    BlockQuadOutput output(PoseStack pose, VertexConsumer vertices) {
        // The mesh is built in frame-local coordinates with translation only.
        var translation = pose.last().pose();
        return (x, y, z, quad, instance) -> vertices.putBlockBakedQuad(
            translation.m30() + x, translation.m31() + y, translation.m32() + z, quad, instance);
    }
}
