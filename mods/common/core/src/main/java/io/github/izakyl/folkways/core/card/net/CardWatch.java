package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** A window opened or closed on a facility's card; the server keeps the watcher told while it is open. */
public record CardWatch(UUID colony, UUID facility, boolean open) implements PlayPayload {
    public static final Type<CardWatch> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "card_watch"));
    public static final PacketCodec<FriendlyByteBuf, CardWatch> STREAM_CODEC = PacketCodec.ofMember(
        (watch, b) -> {
            b.writeUUID(watch.colony);
            b.writeUUID(watch.facility);
            b.writeBoolean(watch.open);
        },
        b -> new CardWatch(b.readUUID(), b.readUUID(), b.readBoolean()));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
