package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

record GhostPasses(VertexBuffer buffer) implements AutoCloseable {
    static Optional<GhostPasses> upload(Consumer<VertexConsumer> draw) {
        return GhostBuffers.upload(draw).map(GhostPasses::new);
    }

    @Override
    public void close() {
        buffer.close();
    }

    static void pass(boolean color, List<GhostPasses> meshes, List<Matrix4f> views, float alpha) {
        RenderType layer = color ? Layers.COLOR : Layers.DEPTH;
        layer.setupRenderState();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            for (int at = 0; at < meshes.size(); at++) {
                VertexBuffer buffer = meshes.get(at).buffer();
                buffer.bind();
                buffer.drawWithShader(views.get(at), RenderSystem.getProjectionMatrix(), shader);
            }
            VertexBuffer.unbind();
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        layer.clearRenderState();
    }

    /**
     * The two passes: depth alone first, through the cutout shader so a leaf's empty pixels write no depth, then
     * colour, faded, only where a face meets the depth already written.
     */
    private static final class Layers extends RenderType {
        static final RenderType DEPTH = create("folkways_ghost_depth", DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS, TRANSIENT_BUFFER_SIZE, false, false,
            CompositeState.builder()
                .setLightmapState(LIGHTMAP)
                .setShaderState(RENDERTYPE_CUTOUT_SHADER)
                .setTextureState(BLOCK_SHEET_MIPPED)
                .setWriteMaskState(DEPTH_WRITE)
                .setOutputState(TRANSLUCENT_TARGET)
                .createCompositeState(false));
        static final RenderType COLOR = create("folkways_ghost_color", DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS, TRANSIENT_BUFFER_SIZE, false, false,
            CompositeState.builder()
                .setLightmapState(LIGHTMAP)
                .setShaderState(RENDERTYPE_TRANSLUCENT_SHADER)
                .setTextureState(BLOCK_SHEET_MIPPED)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE)
                .setOutputState(TRANSLUCENT_TARGET)
                .createCompositeState(false));

        private Layers(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                boolean sorted, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sorted, setup, clear);
        }
    }
}
