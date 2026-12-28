package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

record EditBlueprintPacket(UUID colony, ResourceLocation id, BlueprintShelf.Action action, String name)
        implements PlayPayload {
    static final Type<EditBlueprintPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_core", "edit_blueprint"));
    static final PacketCodec<FriendlyByteBuf, EditBlueprintPacket> STREAM_CODEC = PacketCodec.of(
        (buffer, packet) -> {
            buffer.writeUUID(packet.colony());
            buffer.writeResourceLocation(packet.id());
            buffer.writeEnum(packet.action());
            buffer.writeUtf(packet.name(), 128);
        }, buffer -> new EditBlueprintPacket(buffer.readUUID(), buffer.readResourceLocation(),
            buffer.readEnum(BlueprintShelf.Action.class), buffer.readUtf(128)));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
