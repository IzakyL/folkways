package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/** Collect overlay geometry only while Fabric is accepting submits for this level. */
@FunctionalInterface
public interface OverlayBuffers {
    VertexConsumer getBuffer(RenderType layer);

    default int tint(int color) {
        return color;
    }

    static OverlayBuffers tinted(OverlayBuffers vertices, IntUnaryOperator tint) {
        return new OverlayBuffers() {
            @Override
            public VertexConsumer getBuffer(RenderType layer) {
                return vertices.getBuffer(layer);
            }

            @Override
            public int tint(int color) {
                return tint.applyAsInt(color);
            }
        };
    }

    static void collect(SubmitNodeCollector collector, CameraRenderState camera, Runnable draw) {
        var buffers = new BufferSource(collector, camera);
        ScopedValue.where(BufferSource.ACTIVE, buffers).run(() -> {
            draw.run();
            buffers.endBatch();
        });
    }

    static Matrix4f projection() {
        return current().camera.projectionMatrix;
    }

    static BufferSource current() {
        return BufferSource.ACTIVE.get();
    }

    static void text(String text, float x, float y, int color, boolean shadow, Matrix4f matrix,
            OverlayBuffers buffers, Font.DisplayMode mode, int background, int light) {
        text(Component.literal(text).getVisualOrderText(), x, y, color, shadow, matrix, buffers, mode, background, light);
    }

    static void text(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f matrix,
            OverlayBuffers buffers, Font.DisplayMode mode, int background, int light) {
        var pose = new PoseStack();
        pose.mulPose(matrix);
        current().endBatch();
        current().collector.submitText(pose, x, y, text, shadow, mode, light,
            buffers.tint(color), buffers.tint(background), 0);
    }

    final class BufferSource implements OverlayBuffers {
        private static final ScopedValue<BufferSource> ACTIVE = ScopedValue.newInstance();
        private final Map<RenderType, CapturedVertices> layers = new LinkedHashMap<>();
        final SubmitNodeCollector collector;
        final CameraRenderState camera;

        private BufferSource(SubmitNodeCollector collector, CameraRenderState camera) {
            this.camera = camera;
            this.collector = collector;
        }

        @Override
        public VertexConsumer getBuffer(RenderType layer) {
            return layers.computeIfAbsent(layer, ignored -> new CapturedVertices());
        }

        public void endBatch(RenderType layer) {
            var vertices = layers.remove(layer);
            if (vertices != null && !vertices.isEmpty()) {
                collector.submitCustomGeometry(new PoseStack(), layer, vertices::emit);
            }
        }

        public void endBatch() {
            for (var layer : layers.keySet().toArray(RenderType[]::new)) {
                endBatch(layer);
            }
        }
    }
}
