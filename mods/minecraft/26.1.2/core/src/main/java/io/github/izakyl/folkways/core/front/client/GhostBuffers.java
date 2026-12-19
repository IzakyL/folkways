package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

record GhostBuffers(GpuBuffer vertices, int indexCount) implements AutoCloseable {
    private static final RenderSetup TEXTURES = RenderSetup.builder(GhostPipelines.COLOR)
        .withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS).useLightmap().createRenderSetup();

    static Optional<GhostBuffers> upload(Consumer<VertexConsumer> draw) {
        try (var bytes = new ByteBufferBuilder(262144)) {
            var builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            draw.accept(builder);
            try (var mesh = builder.build()) {
                if (mesh == null) {
                    return Optional.empty();
                }
                var vertices = RenderSystem.getDevice().createBuffer(() -> "Folkways ghost vertices",
                    GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                return Optional.of(new GhostBuffers(vertices, mesh.drawState().indexCount()));
            }
        }
    }

    void draw(boolean color, Matrix4f view, float alpha) {
        RenderPipeline layer = color ? GhostPipelines.COLOR : GhostPipelines.DEPTH;
        var target = Minecraft.getInstance().getMainRenderTarget();
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        var indexBuffer = indices.getBuffer(indexCount);
        var transform = RenderSystem.getDynamicUniforms().writeTransform(view,
            new Vector4f(1, 1, 1, alpha), new Vector3f(), new Matrix4f());
        var textures = TEXTURES.getTextures();
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Folkways ghosts",
                target.getColorTextureView(), OptionalInt.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(layer);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transform);
            textures.forEach((name, texture) -> pass.bindTexture(name, texture.textureView(), texture.sampler()));
            pass.setVertexBuffer(0, vertices);
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(0, 0, indexCount, 1);
        }
    }

    @Override
    public void close() {
        vertices.close();
    }
}
