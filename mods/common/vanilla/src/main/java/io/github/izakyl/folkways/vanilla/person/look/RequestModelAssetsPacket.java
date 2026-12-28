package io.github.izakyl.folkways.vanilla.person.look;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import net.minecraft.network.FriendlyByteBuf;

public record RequestModelAssetsPacket(String fingerprint) implements PlayPayload {
    private static final int MAX_FINGERPRINT_LENGTH = 64;

    public static final Type<RequestModelAssetsPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_vanilla", "resident_model_request")
    );
    public static final PacketCodec<FriendlyByteBuf, RequestModelAssetsPacket> STREAM_CODEC =
        PacketCodec.ofMember(RequestModelAssetsPacket::encode, RequestModelAssetsPacket::decode);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(fingerprint, MAX_FINGERPRINT_LENGTH);
    }

    private static RequestModelAssetsPacket decode(FriendlyByteBuf buffer) {
        return new RequestModelAssetsPacket(buffer.readUtf(MAX_FINGERPRINT_LENGTH));
    }
}
