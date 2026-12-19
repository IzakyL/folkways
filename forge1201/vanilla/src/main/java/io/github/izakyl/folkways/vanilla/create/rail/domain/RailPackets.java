package io.github.izakyl.folkways.vanilla.create.rail.domain;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.shell.create.rail.domain.TrainCrew;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import io.github.izakyl.folkways.core.forge.net.RegisterPayloadHandlersEvent;
import io.github.izakyl.folkways.core.forge.net.IPayloadContext;

public final class RailPackets {

    private static volatile List<UUID> recognized = List.of();

    private static volatile Map<UUID, TrainCrew> crews = Map.of();

    private RailPackets() {
    }
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(FolkwaysCoreMod.NETWORK_VERSION);
        registrar.playToServer(RequestRosterPacket.TYPE, RequestRosterPacket.STREAM_CODEC,
            RailPackets::handleRequest);
        registrar.playToClient(RosterSyncPacket.TYPE, RosterSyncPacket.STREAM_CODEC,
            RailPackets::handleSync);
    }

    private static void handleRequest(RequestRosterPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        context.enqueueWork(() -> Books.actingFor(player, packet.colonyId())
            .flatMap(colony -> RailContent.presenceIn(colony.service(RailContent.ID, Object.class)))
            .ifPresent(trains -> PacketDistributor.sendToPlayer(player,
                new RosterSyncPacket(trains.taken(), trains.crews()))));
    }

    private static void handleSync(RosterSyncPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            recognized = packet.trains();
            crews = packet.crews();
        });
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
