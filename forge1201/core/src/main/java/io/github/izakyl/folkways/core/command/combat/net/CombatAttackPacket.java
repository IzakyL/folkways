package io.github.izakyl.folkways.core.command.combat.net;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only identifiers cross the network; the server resolves and authenticates the live actors. */
public record CombatAttackPacket(UUID colonyId, List<UUID> residents, UUID target, long request)
    implements CustomPacketPayload {
    public static final Type<CombatAttackPacket> TYPE =
        new Type<>(new ResourceLocation("folkways_core", "combat_attack"));
    public static final StreamCodec<FriendlyByteBuf, CombatAttackPacket> STREAM_CODEC =
        StreamCodec.ofMember(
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
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
