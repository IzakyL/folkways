package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.BlockRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.joml.Matrix4f;

final class GhostBuffers implements AutoCloseable {
    private static final BlockRenderPipelineVariant DEPTH_ONLY = new BlockRenderPipelineVariant(
        "folkways_ghost_depth", new ColorTargetState(Optional.empty(), 0), false, true, 0.1f);
    private static final RenderType DEPTH = RenderType.create("folkways_ghost_depth",
        RenderSetup.nonOitBuilder(RenderPipelines.block(new RenderPipelines.BlockParameters(DEPTH_ONLY, null)))
            .useLightmap().withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS).createRenderSetup());

    private CapturedVertices vertices;

    private GhostBuffers(CapturedVertices vertices) {
        this.vertices = vertices;
    }

    static Optional<GhostBuffers> upload(Consumer<VertexConsumer> draw) {
        var vertices = new CapturedVertices();
        draw.accept(vertices);
        return vertices.isEmpty() ? Optional.empty() : Optional.of(new GhostBuffers(vertices));
    }

    void draw(boolean color, Matrix4f view, float alpha) {
        var pose = new PoseStack();
        pose.mulPose(view);
        var mesh = vertices;
        var layer = color ? RenderTypes.translucentMovingBlock() : DEPTH;
        OverlayBuffers.current().collector.order(color ? 1 : 0).submitCustomGeometry(pose, layer,
            (transform, target) -> mesh.emit(transform, new Fading(target, Math.round(alpha * 255))));
    }

    @Override
    public void close() {
        // Previously submitted frames retain their own references until the renderer consumes them.
        vertices = null;
    }
}
