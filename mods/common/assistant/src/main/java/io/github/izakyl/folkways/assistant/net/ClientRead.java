package io.github.izakyl.folkways.assistant.net;

import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record ClientRead(UUID runId, UUID requestId, String path) implements PlayPayload {

    public static final Type<ClientRead> TYPE = new Type<>(
            PlatformIds.of(AssistantMod.ID, "client_read"));

    public static final PacketCodec<FriendlyByteBuf, ClientRead> CODEC = PacketCodec.of(
            (buffer, request) -> {
                buffer.writeUUID(request.runId());
                buffer.writeUUID(request.requestId());
                buffer.writeUtf(request.path(), 128);
            }, buffer -> new ClientRead(buffer.readUUID(), buffer.readUUID(), buffer.readUtf(128)));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
