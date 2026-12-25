package io.github.izakyl.folkways.core.command.combat.net;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Follow the target, or the player who sends this when none is named. */
public record CombatFollowPacket(
    long request,
    UUID colonyId,
    List<UUID> residents,
    Optional<UUID> target)
    implements CustomPacketPayload {
    public static final Type<CombatFollowPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath("folkways_core", "combat_follow"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CombatFollowPacket> STREAM_CODEC =
        StreamCodec.ofMember(CombatFollowPacket::encode, CombatFollowPacket::decode);

    public CombatFollowPacket {
        residents = List.copyOf(residents);
        if (request <= 0 || residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
            throw new IllegalArgumentException("invalid follow order");
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeUUID(colonyId);
        CombatSelectionPacket.writeIds(buffer, residents);
        buffer.writeBoolean(target.isPresent());
        target.ifPresent(buffer::writeUUID);
    }

    private static CombatFollowPacket decode(RegistryFriendlyByteBuf buffer) {
        return new CombatFollowPacket(
            buffer.readVarLong(),
            buffer.readUUID(),
            CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS),
            buffer.readBoolean() ? Optional.of(buffer.readUUID()) : Optional.empty());
    }
}
