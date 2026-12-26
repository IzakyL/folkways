package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Stop is a replacement squad order, not a release of the player's selection or shortcuts. */
public record CombatStopPacket(long request, UUID colonyId, List<UUID> residents) implements PlayPayload {
    public static final Type<CombatStopPacket> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "combat_stop"));
    public static final PacketCodec<FriendlyByteBuf, CombatStopPacket> STREAM_CODEC =
        PacketCodec.ofMember(
        CombatStopPacket::encode,
        buffer ->
            new CombatStopPacket(
                buffer.readVarLong(),
                buffer.readUUID(),
                CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS)));

    public CombatStopPacket {
        residents = List.copyOf(residents);
        if (request <= 0 || residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
            throw new IllegalArgumentException("invalid stop selection");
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
    }
}
