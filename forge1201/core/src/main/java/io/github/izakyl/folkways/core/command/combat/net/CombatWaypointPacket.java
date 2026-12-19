package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** One immediately executable waypoint; subsequent clicks extend the same actual squad's queue. */
public record CombatWaypointPacket(
    long request, UUID colonyId, List<UUID> residents, WorldPos point, boolean attackMove)
    implements CustomPacketPayload {
    public static final Type<CombatWaypointPacket> TYPE =
        new Type<>(new ResourceLocation("folkways_core", "combat_waypoint"));
    public static final StreamCodec<FriendlyByteBuf, CombatWaypointPacket> STREAM_CODEC =
        StreamCodec.ofMember(CombatWaypointPacket::encode, CombatWaypointPacket::decode);

    public CombatWaypointPacket {
        residents = List.copyOf(residents);
        if (request <= 0 || residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
            throw new IllegalArgumentException("invalid waypoint selection");
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeUUID(colonyId);
        CombatSelectionPacket.writeIds(buffer, residents);
        point.write(buffer);
        buffer.writeBoolean(attackMove);
    }

    private static CombatWaypointPacket decode(FriendlyByteBuf buffer) {
        return new CombatWaypointPacket(
            buffer.readVarLong(),
            buffer.readUUID(),
            CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS),
            WorldPos.read(buffer),
            buffer.readBoolean());
    }
}
