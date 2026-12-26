package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Whether a press was carried out, and if not, the refusal notice. */
public record CardReply(long request, UUID facility, Optional<Notice> refused) implements PlayPayload {
    public static final Type<CardReply> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "card_reply"));
    public static final PacketCodec<FriendlyByteBuf, CardReply> STREAM_CODEC = PacketCodec.ofMember(
        (reply, b) -> {
            b.writeVarLong(reply.request);
            b.writeUUID(reply.facility);
            b.writeOptional(reply.refused, (out, refusal) -> refusal.encode(out));
        },
        b -> new CardReply(b.readVarLong(), b.readUUID(), b.readOptional(Notice::decode)));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
