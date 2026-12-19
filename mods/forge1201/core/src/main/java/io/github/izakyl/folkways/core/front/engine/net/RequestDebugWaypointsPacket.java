package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RequestDebugWaypointsPacket(UUID colony) implements CustomPacketPayload {
    public static final Type<RequestDebugWaypointsPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "request_debug_waypoints"));
    public static final StreamCodec<FriendlyByteBuf, RequestDebugWaypointsPacket> STREAM_CODEC =
        StreamCodec.composite(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, RequestDebugWaypointsPacket::colony,
            RequestDebugWaypointsPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
