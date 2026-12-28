package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;

public final class UnitPackets {
    private static final Map<ServerPlayer, Long> REQUESTS = new WeakHashMap<>();

    private UnitPackets() {
    }

    static void send(UnitRequest request) {
        Packets.sendToServer(request);
    }

    static void register(PlayChannel channel) {
        channel.toServer(UnitRequest.TYPE, UnitRequest.STREAM_CODEC, UnitPackets::handle);
        channel.toClient(UnitReply.TYPE, UnitReply.STREAM_CODEC, packet -> ClientUnits.accept(packet));
        channel.toClient(FocusMark.TYPE, FocusMark.STREAM_CODEC, packet -> ClientUnits.accept(packet));
    }

    private static void handle(UnitRequest packet, ServerPlayer player) {
        long last = REQUESTS.getOrDefault(player, -1L);
        if (packet.request() <= last) {
            Packets.sendToPlayer(player, new UnitReply(packet.request(), packet.colony(),
                Vehicles.Result.refused("stale"), Optional.empty()));
            return;
        }
        REQUESTS.put(player, packet.request());
        Packets.sendToPlayer(player, UnitOrders.handle(player, packet));
    }
}
