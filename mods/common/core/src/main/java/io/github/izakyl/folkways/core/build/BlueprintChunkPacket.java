package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import net.minecraft.network.FriendlyByteBuf;

// One slice of a file too big for an UploadBlueprintPacket; the upload that follows them carries no file of its own.
public record BlueprintChunkPacket(int index, int count, byte[] chunk) implements PlayPayload {

    public static final Type<BlueprintChunkPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_core", "blueprint_chunk"));

    public static final PacketCodec<FriendlyByteBuf, BlueprintChunkPacket> STREAM_CODEC =
        PacketCodec.ofMember(BlueprintChunkPacket::encode, BlueprintChunkPacket::decode);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(index);
        buffer.writeVarInt(count);
        buffer.writeByteArray(chunk);
    }

    private static BlueprintChunkPacket decode(FriendlyByteBuf buffer) {
        return new BlueprintChunkPacket(buffer.readVarInt(), buffer.readVarInt(),
            buffer.readByteArray(UploadBlueprintPacket.MAX_BYTES));
    }
}
