package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Route markers represent committed server orders, never an unsubmitted client draft. */
public record CombatWaypointReply(
    long request,
    UUID colonyId,
    WorldPos at,
    List<UUID> residents,
    List<WorldPos> points,
    int cycleStart,
    boolean open,
    boolean accepted,
    Intent intent,
    CombatOrderState state)
    implements CustomPacketPayload {
    public enum Intent {
        MOVE,
        ATTACK,
        WAYPOINT,
        STOP
    }

    public static final Type<CombatWaypointReply> TYPE =
        new Type<>(new ResourceLocation("folkways_core", "combat_waypoint_reply"));
    public static final StreamCodec<FriendlyByteBuf, CombatWaypointReply> STREAM_CODEC =
        StreamCodec.ofMember(CombatWaypointReply::encode, CombatWaypointReply::decode);

    public CombatWaypointReply {
        residents = List.copyOf(residents);
        points = List.copyOf(points);
        if (residents.size() > CombatPackets.MAX_MEMBERS || points.size() > CombatPackets.MAX_POINTS) {
            throw new IllegalArgumentException("invalid committed route snapshot");
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public boolean attackMove() {
        return state.attackMove();
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeUUID(colonyId);
        at.write(buffer);
        CombatSelectionPacket.writeIds(buffer, residents);
        buffer.writeVarInt(points.size());
        points.forEach(point -> point.write(buffer));
        buffer.writeVarInt(cycleStart);
        buffer.writeBoolean(open);
        buffer.writeBoolean(accepted);
        buffer.writeEnum(intent);
        state.write(buffer);
    }

    private static CombatWaypointReply decode(FriendlyByteBuf buffer) {
        long request = buffer.readVarLong();
        UUID colony = buffer.readUUID();
        WorldPos at = WorldPos.read(buffer);
        List<UUID> residents = CombatSelectionPacket.readIds(buffer, CombatPackets.MAX_MEMBERS);
        int count = buffer.readVarInt();
        if (count < 0 || count > CombatPackets.MAX_POINTS) {
            throw new IllegalArgumentException("invalid route points");
        }
        List<WorldPos> points = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            points.add(WorldPos.read(buffer));
        }
        return new CombatWaypointReply(
            request,
            colony,
            at,
            residents,
            points,
            buffer.readVarInt(),
            buffer.readBoolean(),
            buffer.readBoolean(),
            buffer.readEnum(Intent.class),
            CombatOrderState.read(buffer));
    }
}
