package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.card.api.notice.Notice;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Whether a press was carried out, and if not, the refusal notice. */
public record CardReply(long request, UUID facility, Optional<Notice> refused) implements CustomPacketPayload {
    public static final Type<CardReply> TYPE =
        new Type<>(new ResourceLocation("folkways_core", "card_reply"));
    public static final StreamCodec<FriendlyByteBuf, CardReply> STREAM_CODEC = StreamCodec.ofMember(
        (reply, b) -> {
            b.writeVarLong(reply.request);
            b.writeUUID(reply.facility);
            b.writeOptional(reply.refused, (out, refusal) -> refusal.encode(out));
        },
        b -> new CardReply(b.readVarLong(), b.readUUID(), b.readOptional(Notice::decode)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
