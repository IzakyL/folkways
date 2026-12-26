package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record DebugStatePacket(Optional<UUID> colony) implements PlayPayload {
    public static final Type<DebugStatePacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "debug_state"));
    public static final PacketCodec<FriendlyByteBuf, DebugStatePacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.optional(PacketFields.UUID_CODEC), DebugStatePacket::colony,
        DebugStatePacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
