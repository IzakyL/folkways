package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.joml.Matrix4f;

record GhostPasses(GhostBuffers buffer) implements AutoCloseable {
    static Optional<GhostPasses> upload(Consumer<VertexConsumer> draw) {
        return GhostBuffers.upload(draw).map(GhostPasses::new);
    }

    static void pass(boolean color, List<GhostPasses> meshes, List<Matrix4f> views, float alpha) {
        for (int at = 0; at < meshes.size(); at++) {
            meshes.get(at).buffer.draw(color, views.get(at), alpha);
        }
    }

    @Override
    public void close() {
        buffer.close();
    }
}
