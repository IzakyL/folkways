package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record RequestDebugFocusPacket(UUID colony, DebugTarget target) implements PlayPayload {
    public static final Type<RequestDebugFocusPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "request_debug_focus"));
    public static final PacketCodec<FriendlyByteBuf, RequestDebugFocusPacket> STREAM_CODEC =
        PacketCodec.composite(
        PacketFields.UUID_CODEC, RequestDebugFocusPacket::colony,
        DebugTarget.STREAM_CODEC, RequestDebugFocusPacket::target,
        RequestDebugFocusPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
