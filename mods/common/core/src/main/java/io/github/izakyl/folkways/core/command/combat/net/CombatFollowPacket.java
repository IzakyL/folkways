package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Follow the target, or the player who sends this when none is named. */
public record CombatFollowPacket(
    long request,
    UUID colonyId,
    List<UUID> residents,
    Optional<UUID> target)
    implements PlayPayload {
    public static final Type<CombatFollowPacket> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "combat_follow"));
    public static final PacketCodec<FriendlyByteBuf, CombatFollowPacket> STREAM_CODEC =
        PacketCodec.ofMember(CombatFollowPacket::encode, CombatFollowPacket::decode);

    public CombatFollowPacket {
        residents = List.copyOf(residents);
        if (request <= 0 || residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
            throw new IllegalArgumentException("invalid follow order");
        }
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeUUID(colonyId);
        CombatSelectionPacket.writeIds(buffer, residents);
        buffer.writeBoolean(target.isPresent());
        target.ifPresent(buffer::writeUUID);
    }

    private static CombatFollowPacket decode(FriendlyByteBuf buffer) {
        return new CombatFollowPacket(
            buffer.readVarLong(),
            buffer.readUUID(),
            CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS),
            buffer.readBoolean() ? Optional.of(buffer.readUUID()) : Optional.empty());
    }
}
