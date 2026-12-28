package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Only identifiers cross the network; the server resolves and authenticates the live actors. */
public record CombatAttackPacket(UUID colonyId, List<UUID> residents, UUID target, long request)
    implements PlayPayload {
    public static final Type<CombatAttackPacket> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "combat_attack"));
    public static final PacketCodec<FriendlyByteBuf, CombatAttackPacket> STREAM_CODEC =
        PacketCodec.ofMember(
        CombatAttackPacket::encode,
        buffer ->
            new CombatAttackPacket(
                buffer.readUUID(),
                CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS),
                buffer.readUUID(),
                buffer.readVarLong()));

    public CombatAttackPacket {
        residents = List.copyOf(residents);
        if (residents.size() > CombatPackets.MAX_MEMBERS) {
            throw new IllegalArgumentException("too many residents");
        }
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(colonyId);
        CombatSelectionPacket.writeIds(buffer, residents);
        buffer.writeUUID(target);
        buffer.writeVarLong(request);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
