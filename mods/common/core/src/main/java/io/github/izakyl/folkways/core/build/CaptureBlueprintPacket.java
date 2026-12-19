package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record CaptureBlueprintPacket(UUID colony, BlockPos from, BlockPos to, String name) implements PlayPayload {
    public static final Type<CaptureBlueprintPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_core", "capture_blueprint"));
    public static final PacketCodec<FriendlyByteBuf, CaptureBlueprintPacket> STREAM_CODEC = PacketCodec.of(
        (buffer, packet) -> {
            buffer.writeUUID(packet.colony());
            buffer.writeBlockPos(packet.from());
            buffer.writeBlockPos(packet.to());
            buffer.writeUtf(packet.name(), 128);
        }, buffer -> new CaptureBlueprintPacket(buffer.readUUID(), buffer.readBlockPos(), buffer.readBlockPos(),
            buffer.readUtf(128)));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
