package io.github.izakyl.folkways.assistant.net;

import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

// The revision identifies one review unit. In creative, raise sets down its builds at once.
public record ActionRequest(UUID requestId, String revision, boolean accept, boolean raise)
        implements PlayPayload {

    public static final Type<ActionRequest> TYPE = new Type<>(
            PlatformIds.of(AssistantMod.ID, "action_request"));

    public static final PacketCodec<FriendlyByteBuf, ActionRequest> CODEC = PacketCodec.of(
            (buffer, request) -> {
                buffer.writeUUID(request.requestId());
                buffer.writeUtf(request.revision(), 160);
                buffer.writeBoolean(request.accept());
                buffer.writeBoolean(request.raise());
            }, buffer -> new ActionRequest(buffer.readUUID(), buffer.readUtf(160), buffer.readBoolean(),
                    buffer.readBoolean()));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
