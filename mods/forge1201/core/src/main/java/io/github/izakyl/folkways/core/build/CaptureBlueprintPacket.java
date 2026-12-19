package io.github.izakyl.folkways.core.build;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CaptureBlueprintPacket(UUID colony, BlockPos from, BlockPos to, String name) implements CustomPacketPayload {
    public static final Type<CaptureBlueprintPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_core", "capture_blueprint"));
    public static final StreamCodec<FriendlyByteBuf, CaptureBlueprintPacket> STREAM_CODEC = StreamCodec.of(
        (buffer, packet) -> {
            buffer.writeUUID(packet.colony());
            buffer.writeBlockPos(packet.from());
            buffer.writeBlockPos(packet.to());
            buffer.writeUtf(packet.name(), 128);
        }, buffer -> new CaptureBlueprintPacket(buffer.readUUID(), buffer.readBlockPos(), buffer.readBlockPos(),
            buffer.readUtf(128)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
