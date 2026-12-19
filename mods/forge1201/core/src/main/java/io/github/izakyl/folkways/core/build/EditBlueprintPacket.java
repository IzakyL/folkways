package io.github.izakyl.folkways.core.build;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

record EditBlueprintPacket(UUID colony, ResourceLocation id, BlueprintShelf.Action action, String name)
        implements CustomPacketPayload {
    static final Type<EditBlueprintPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_core", "edit_blueprint"));
    static final StreamCodec<FriendlyByteBuf, EditBlueprintPacket> STREAM_CODEC = StreamCodec.of(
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
