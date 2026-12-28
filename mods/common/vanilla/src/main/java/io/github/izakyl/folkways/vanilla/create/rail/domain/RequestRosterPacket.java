package io.github.izakyl.folkways.vanilla.create.rail.domain;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record RequestRosterPacket(UUID colonyId) implements PlayPayload {

    public static final Type<RequestRosterPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_vanilla", "request_roster"));

    public static final PacketCodec<FriendlyByteBuf, RequestRosterPacket> STREAM_CODEC =
        PacketCodec.ofMember(RequestRosterPacket::encode, RequestRosterPacket::decode);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(colonyId);
    }

    private static RequestRosterPacket decode(FriendlyByteBuf buffer) {
        return new RequestRosterPacket(buffer.readUUID());
    }
}
