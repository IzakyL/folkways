package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The colony's answer to an overhead pick. */
public record PickedPacket(int request, UUID colonyId, Kind kind, Optional<UUID> id, int entityId,
                           Component title, List<Line> lines) implements CustomPacketPayload {

    public enum Kind {
        NONE, FACILITY, RESIDENT
    }

    public static final Type<PickedPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "picked"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PickedPacket> STREAM_CODEC =
        StreamCodec.ofMember(PickedPacket::encode, PickedPacket::decode);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Line>> LINES = SyncCodecs.lines(LookLines.MAX_LINES);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(RegistryFriendlyByteBuf b) {
        b.writeVarInt(request);
        b.writeUUID(colonyId);
        b.writeEnum(kind);
        b.writeOptional(id, (out, value) -> out.writeUUID(value));
        b.writeVarInt(entityId);
        ComponentSerialization.STREAM_CODEC.encode(b, title);
        LINES.encode(b, lines);
    }

    private static PickedPacket decode(RegistryFriendlyByteBuf b) {
        return new PickedPacket(b.readVarInt(), b.readUUID(), b.readEnum(Kind.class),
            b.readOptional(in -> in.readUUID()), b.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(b),
            LINES.decode(b));
    }
}
