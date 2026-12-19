package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
public final class CombatNetwork {
    private CombatNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        // Selection leases, shortcut operations and immediate waypoint acknowledgements must match on both sides.
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToServer(CombatSelectionPacket.TYPE, CombatSelectionPacket.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        CombatPackets.handle(player, packet);
                    }
                }))
            .playToServer(CombatAttackPacket.TYPE, CombatAttackPacket.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        CombatPackets.handle(player, packet);
                    }
                }))
            .playToServer(CombatStopPacket.TYPE, CombatStopPacket.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        CombatPackets.handle(player, packet);
                    }
                }))
            .playToServer(CombatControlPacket.TYPE, CombatControlPacket.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        CombatPackets.control(player, packet);
                    }
                }))
            .playToClient(CombatControlReply.TYPE, CombatControlReply.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> CombatPackets.handle(packet)))
            .playToServer(CombatWaypointPacket.TYPE, CombatWaypointPacket.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        CombatPackets.handle(player, packet);
                    }
                }))
            .playToClient(CombatWaypointReply.TYPE, CombatWaypointReply.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> CombatPackets.handle(packet)))
            .playToServer(RequestRoster.TYPE, RequestRoster.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        CombatPackets.handle(player, packet);
                    }
                }))
            .playToClient(RosterReply.TYPE, RosterReply.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> CombatPackets.handle(packet)));
    }

    public record RequestRoster(long request) implements CustomPacketPayload {
        static final Type<RequestRoster> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("folkways_core", "combat_roster_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, RequestRoster> STREAM_CODEC =
            StreamCodec.ofMember(
            (packet, buffer) -> buffer.writeVarLong(packet.request()),
            buffer -> new RequestRoster(buffer.readVarLong()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RosterReply(long request, UUID colony, WorldPos at, Set<UUID> residents, CombatOrderState state)
        implements CustomPacketPayload {
        static final Type<RosterReply> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("folkways_core", "combat_roster"));
        static final StreamCodec<RegistryFriendlyByteBuf, RosterReply> STREAM_CODEC =
            StreamCodec.ofMember(RosterReply::encode, RosterReply::decode);

        public RosterReply {
            residents = Set.copyOf(residents);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        private void encode(RegistryFriendlyByteBuf buffer) {
            buffer.writeVarLong(request);
            buffer.writeBoolean(colony != null);
            if (colony != null) {
                buffer.writeUUID(colony);
            }
            at.write(buffer);
            CombatSelectionPacket.writeIds(buffer, residents);
            state.write(buffer);
        }

        private static RosterReply decode(RegistryFriendlyByteBuf buffer) {
            long request = buffer.readVarLong();
            UUID colony = buffer.readBoolean() ? buffer.readUUID() : null;
            WorldPos at = WorldPos.read(buffer);
            Set<UUID> residents = Set.copyOf(CombatSelectionPacket.readIds(buffer));
            return new RosterReply(request, colony, at, residents, CombatOrderState.read(buffer));
        }
    }
}
