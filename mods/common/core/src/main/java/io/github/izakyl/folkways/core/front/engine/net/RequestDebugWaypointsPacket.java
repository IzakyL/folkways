package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record RequestDebugWaypointsPacket(UUID colony) implements PlayPayload {
    public static final Type<RequestDebugWaypointsPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "request_debug_waypoints"));
    public static final PacketCodec<FriendlyByteBuf, RequestDebugWaypointsPacket> STREAM_CODEC =
        PacketCodec.composite(PacketFields.UUID_CODEC, RequestDebugWaypointsPacket::colony,
            RequestDebugWaypointsPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
