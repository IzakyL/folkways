package io.github.izakyl.folkways.core.build;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

record EditBlueprintPacket(UUID colony, ResourceLocation id, BlueprintShelf.Action action, String name)
        implements CustomPacketPayload {
    static final Type<EditBlueprintPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath("folkways_core", "edit_blueprint"));
    static final StreamCodec<RegistryFriendlyByteBuf, EditBlueprintPacket> STREAM_CODEC = StreamCodec.of(
        (buffer, packet) -> {
            buffer.writeUUID(packet.colony());
            buffer.writeResourceLocation(packet.id());
            buffer.writeEnum(packet.action());
            buffer.writeUtf(packet.name(), 128);
        }, buffer -> new EditBlueprintPacket(buffer.readUUID(), buffer.readResourceLocation(),
            buffer.readEnum(BlueprintShelf.Action.class), buffer.readUtf(128)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
