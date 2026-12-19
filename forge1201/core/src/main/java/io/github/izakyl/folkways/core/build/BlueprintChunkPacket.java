package io.github.izakyl.folkways.core.build;

import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// One slice of a file too big for an UploadBlueprintPacket; the upload that follows them carries no file of its own.
public record BlueprintChunkPacket(int index, int count, byte[] chunk) implements CustomPacketPayload {

    public static final Type<BlueprintChunkPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_core", "blueprint_chunk"));

    public static final StreamCodec<FriendlyByteBuf, BlueprintChunkPacket> STREAM_CODEC =
        StreamCodec.ofMember(BlueprintChunkPacket::encode, BlueprintChunkPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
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
