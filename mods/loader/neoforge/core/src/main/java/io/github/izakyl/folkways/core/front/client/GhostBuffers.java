package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.model.data.ModelData;

final class GhostBuffers {
    private GhostBuffers() {
    }

    static ModelData emptyData() {
        return ModelData.EMPTY;
    }

    static Optional<VertexBuffer> upload(Consumer<VertexConsumer> draw) {
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(RenderType.translucent().bufferSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            draw.accept(builder);
            MeshData mesh = builder.build();
            if (mesh == null) {
                return Optional.empty();
            }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(mesh);
            VertexBuffer.unbind();
            return Optional.of(buffer);
        }
    }
}
