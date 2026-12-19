package io.github.izakyl.folkways.vanilla.create.rail.domain;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RequestRosterPacket(UUID colonyId) implements CustomPacketPayload {

    public static final Type<RequestRosterPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_vanilla", "request_roster"));

    public static final StreamCodec<FriendlyByteBuf, RequestRosterPacket> STREAM_CODEC =
        StreamCodec.ofMember(RequestRosterPacket::encode, RequestRosterPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(colonyId);
    }

    private static RequestRosterPacket decode(FriendlyByteBuf buffer) {
        return new RequestRosterPacket(buffer.readUUID());
    }
}
