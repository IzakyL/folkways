package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Ordered selection and shortcut operations, resolved against the server's current selection. */
public record CombatControlPacket(long request, UUID colonyId, Operation operation, int slot, List<UUID> residents)
    implements PlayPayload {
    public enum Operation {
        SELECT,
        BIND,
        RECALL,
        HEARTBEAT,
        CLEAR,
        RELEASE,
        SUSPEND
    }

    public static final Type<CombatControlPacket> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "combat_control"));
    public static final PacketCodec<FriendlyByteBuf, CombatControlPacket> STREAM_CODEC =
        PacketCodec.ofMember(CombatControlPacket::encode, CombatControlPacket::decode);

    public CombatControlPacket {
        residents = List.copyOf(residents);
        if (request <= 0
            || residents.size() > CombatPackets.MAX_MEMBERS
            || slot < 0
            || slot > 9
            || operation != Operation.SELECT && operation != Operation.RELEASE && !residents.isEmpty()
            || operation == Operation.RELEASE && residents.isEmpty()) {
            throw new IllegalArgumentException("invalid combat control operation");
        }
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeUUID(colonyId);
        buffer.writeEnum(operation);
        buffer.writeByte(slot);
        CombatSelectionPacket.writeIds(buffer, residents);
    }

    private static CombatControlPacket decode(FriendlyByteBuf buffer) {
        return new CombatControlPacket(
            buffer.readVarLong(),
            buffer.readUUID(),
            buffer.readEnum(Operation.class),
            buffer.readUnsignedByte(),
            CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS));
    }
}
