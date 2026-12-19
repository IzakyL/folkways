package io.github.izakyl.folkways.vanilla.person.look;

import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ModelAssetPacket(String fingerprint, String path, int index, int count, byte[] chunk)
        implements CustomPacketPayload {

    public static final int CHUNK_BYTES = 96 * 1024;
    private static final int MAX_FINGERPRINT_LENGTH = 64;

    public static final Type<ModelAssetPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_vanilla", "resident_model_asset")
    );
    public static final StreamCodec<FriendlyByteBuf, ModelAssetPacket> STREAM_CODEC =
        StreamCodec.ofMember(ModelAssetPacket::encode, ModelAssetPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(fingerprint, MAX_FINGERPRINT_LENGTH);
        buffer.writeUtf(path);
        buffer.writeVarInt(index);
        buffer.writeVarInt(count);
        buffer.writeByteArray(chunk);
    }

    private static ModelAssetPacket decode(FriendlyByteBuf buffer) {
        String fingerprint = buffer.readUtf(MAX_FINGERPRINT_LENGTH);
        String path = buffer.readUtf();
        int index = buffer.readVarInt();
        int count = buffer.readVarInt();
        return new ModelAssetPacket(fingerprint, path, index, count, buffer.readByteArray(CHUNK_BYTES));
    }
}
