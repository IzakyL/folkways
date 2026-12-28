package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/** The colony's answer to an overhead pick. */
public record PickedPacket(int request, UUID colonyId, Kind kind, Optional<UUID> id, int entityId,
                           Component title, List<Line> lines) implements PlayPayload {

    public enum Kind {
        NONE, FACILITY, RESIDENT
    }

    public static final Type<PickedPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "picked"));
    public static final PacketCodec<FriendlyByteBuf, PickedPacket> STREAM_CODEC =
        PacketCodec.ofMember(PickedPacket::encode, PickedPacket::decode);
    private static final PacketCodec<FriendlyByteBuf, List<Line>> LINES = SyncCodecs.lines(LookLines.MAX_LINES);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf b) {
        b.writeVarInt(request);
        b.writeUUID(colonyId);
        b.writeEnum(kind);
        b.writeOptional(id, (out, value) -> out.writeUUID(value));
        b.writeVarInt(entityId);
        NativeFields.COMPONENT.encode(b, title);
        LINES.encode(b, lines);
    }

    private static PickedPacket decode(FriendlyByteBuf b) {
        return new PickedPacket(b.readVarInt(), b.readUUID(), b.readEnum(Kind.class),
            b.readOptional(in -> in.readUUID()), b.readVarInt(), NativeFields.COMPONENT.decode(b),
            LINES.decode(b));
    }
}
