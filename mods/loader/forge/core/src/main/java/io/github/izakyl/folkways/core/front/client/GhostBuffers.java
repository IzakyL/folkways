package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.client.model.data.ModelData;

final class GhostBuffers {
    private GhostBuffers() {
    }

    static ModelData emptyData() {
        return ModelData.EMPTY;
    }

    static Optional<VertexBuffer> upload(Consumer<VertexConsumer> draw) {
        BufferBuilder builder = new BufferBuilder(RenderType.translucent().bufferSize());
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        draw.accept(builder);
        var mesh = builder.endOrDiscardIfEmpty();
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
