package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** Asks the client to open a window on a facility's card; the window then watches it while it stays open. */
public record CardOpen(UUID colony, UUID facility) implements PlayPayload {
    public static final Type<CardOpen> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "card_open"));
    public static final PacketCodec<FriendlyByteBuf, CardOpen> STREAM_CODEC = PacketCodec.ofMember(
        (open, b) -> {
            b.writeUUID(open.colony);
            b.writeUUID(open.facility);
        },
        b -> new CardOpen(b.readUUID(), b.readUUID()));

    /** Opens the card for the player; its status follows once the window watches it. */
    public static void send(ServerPlayer player, UUID colony, UUID facility) {
        Packets.sendToPlayer(player, new CardOpen(colony, facility));
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
