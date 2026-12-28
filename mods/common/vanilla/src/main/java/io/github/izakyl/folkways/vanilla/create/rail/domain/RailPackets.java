package io.github.izakyl.folkways.vanilla.create.rail.domain;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.shell.create.rail.domain.TrainCrew;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

public final class RailPackets {

    private static volatile List<UUID> recognized = List.of();

    private static volatile Map<UUID, TrainCrew> crews = Map.of();

    private RailPackets() {
    }

    public static void register(PlayChannel channel) {
        channel.toServer(RequestRosterPacket.TYPE, RequestRosterPacket.STREAM_CODEC, RailPackets::handleRequest);
        channel.toClient(RosterSyncPacket.TYPE, RosterSyncPacket.STREAM_CODEC, RailPackets::handleSync);
    }

    private static void handleRequest(RequestRosterPacket packet, ServerPlayer player) {
        Books.actingFor(player, packet.colonyId())
            .flatMap(colony -> RailContent.presenceIn(colony.service(RailContent.ID, Object.class)))
            .ifPresent(trains -> Packets.sendToPlayer(player, new RosterSyncPacket(trains.taken(), trains.crews())));
    }

    private static void handleSync(RosterSyncPacket packet) {
        recognized = packet.trains();
        crews = packet.crews();
    }

    static List<UUID> recognized() {
        return recognized;
    }

    static Optional<TrainCrew> crewOf(UUID train) {
        return Optional.ofNullable(crews.get(train));
    }

    static void forget() {
        recognized = List.of();
        crews = Map.of();
    }
}
