package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public final class CombatNetwork {
    private CombatNetwork() {
    }

    public static void register(PlayChannel channel) {
        UnitPackets.register(channel);
        channel.toServer(CombatSelectionPacket.TYPE, CombatSelectionPacket.STREAM_CODEC,
            (packet, player) -> CombatPackets.handle(player, packet));
        channel.toServer(CombatAttackPacket.TYPE, CombatAttackPacket.STREAM_CODEC,
            (packet, player) -> CombatPackets.handle(player, packet));
        channel.toServer(CombatStopPacket.TYPE, CombatStopPacket.STREAM_CODEC,
            (packet, player) -> CombatPackets.handle(player, packet));
        channel.toServer(CombatControlPacket.TYPE, CombatControlPacket.STREAM_CODEC,
            (packet, player) -> CombatPackets.control(player, packet));
        channel.toClient(CombatControlReply.TYPE, CombatControlReply.STREAM_CODEC,
            CombatPackets::handle);
        channel.toServer(CombatWaypointPacket.TYPE, CombatWaypointPacket.STREAM_CODEC,
            (packet, player) -> CombatPackets.handle(player, packet));
        channel.toServer(CombatFollowPacket.TYPE, CombatFollowPacket.STREAM_CODEC,
            (packet, player) -> CombatPackets.handle(player, packet));
        channel.toClient(CombatWaypointReply.TYPE, CombatWaypointReply.STREAM_CODEC,
            CombatPackets::handle);
        channel.toServer(RequestRoster.TYPE, RequestRoster.STREAM_CODEC,
            (packet, player) -> CombatPackets.handle(player, packet));
        channel.toClient(RosterReply.TYPE, RosterReply.STREAM_CODEC,
            CombatPackets::handle);
    }

    public record RequestRoster(long request) implements PlayPayload {
        static final Type<RequestRoster> TYPE =
            new Type<>(PlatformIds.of("folkways_core", "combat_roster_request"));
        static final PacketCodec<FriendlyByteBuf, RequestRoster> STREAM_CODEC =
            PacketCodec.ofMember(
                (packet, buffer) -> buffer.writeVarLong(packet.request()),
                buffer -> new RequestRoster(buffer.readVarLong()));

        @Override
        public Type<? extends PlayPayload> type() {
            return TYPE;
        }
    }

    public record RosterReply(long request, UUID colony, WorldPos at, Set<UUID> residents, CombatOrderState state)
        implements PlayPayload {
        static final Type<RosterReply> TYPE =
            new Type<>(PlatformIds.of("folkways_core", "combat_roster"));
        static final PacketCodec<FriendlyByteBuf, RosterReply> STREAM_CODEC =
            PacketCodec.ofMember(RosterReply::encode, RosterReply::decode);

        public RosterReply {
            residents = Set.copyOf(residents);
        }

        @Override
        public Type<? extends PlayPayload> type() {
            return TYPE;
        }

        private void encode(FriendlyByteBuf buffer) {
            buffer.writeVarLong(request);
            buffer.writeBoolean(colony != null);
            if (colony != null) {
                buffer.writeUUID(colony);
            }
            at.write(buffer);
            CombatSelectionPacket.writeIds(buffer, residents);
            state.write(buffer);
        }

        private static RosterReply decode(FriendlyByteBuf buffer) {
            long request = buffer.readVarLong();
            UUID colony = buffer.readBoolean() ? buffer.readUUID() : null;
            WorldPos at = WorldPos.read(buffer);
            Set<UUID> residents = Set.copyOf(CombatSelectionPacket.readIds(buffer));
            return new RosterReply(request, colony, at, residents, CombatOrderState.read(buffer));
        }
    }
}
