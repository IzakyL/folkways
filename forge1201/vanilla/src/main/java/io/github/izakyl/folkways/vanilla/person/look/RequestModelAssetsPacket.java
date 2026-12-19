package io.github.izakyl.folkways.vanilla.person.look;

import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RequestModelAssetsPacket(String fingerprint) implements CustomPacketPayload {
    private static final int MAX_FINGERPRINT_LENGTH = 64;

    public static final Type<RequestModelAssetsPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_vanilla", "resident_model_request")
    );
    public static final StreamCodec<FriendlyByteBuf, RequestModelAssetsPacket> STREAM_CODEC =
        StreamCodec.ofMember(RequestModelAssetsPacket::encode, RequestModelAssetsPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(fingerprint, MAX_FINGERPRINT_LENGTH);
    }

    private static RequestModelAssetsPacket decode(FriendlyByteBuf buffer) {
        return new RequestModelAssetsPacket(buffer.readUtf(MAX_FINGERPRINT_LENGTH));
    }
}
