package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.build.district.client.ClientDistricts;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/**
 * What the view from above asks of the colony's districts, and what it is told back: the kinds there are, a paint
 * (or its preview), an action on a district, and the districts near the player. Each question carries a number its
 * answer repeats, so the client can drop answers it has stopped waiting for.
 */
public final class DistrictPackets {

    /** The longest body either way: a stroke of many cells, or the plans of the districts near the player. */
    static final int MOST_CHARACTERS = 4 * 1024 * 1024;

    private DistrictPackets() {
    }

    public static void send(Ask ask) {
        Packets.sendToServer(ask);
    }

    static void send(ServerPlayer player, Answer answer) {
        Packets.sendToPlayer(player, answer);
    }

    public record Ask(UUID colony, int request, String op, String body) implements PlayPayload {
        public static final Type<Ask> TYPE = new Type<>(
            PlatformIds.of(FolkwaysCoreMod.MOD_ID, "district_ask"));
        public static final PacketCodec<FriendlyByteBuf, Ask> STREAM_CODEC = PacketCodec.composite(
            PacketFields.UUID_CODEC, Ask::colony,
            PacketFields.VAR_INT, Ask::request,
            PacketFields.stringUtf8(64), Ask::op,
            PacketFields.stringUtf8(MOST_CHARACTERS), Ask::body,
            Ask::new);

        @Override
        public Type<? extends PlayPayload> type() {
            return TYPE;
        }
    }

    public record Answer(int request, String op, String body) implements PlayPayload {
        public static final Type<Answer> TYPE = new Type<>(
            PlatformIds.of(FolkwaysCoreMod.MOD_ID, "district_answer"));
        public static final PacketCodec<FriendlyByteBuf, Answer> STREAM_CODEC = PacketCodec.composite(
            PacketFields.VAR_INT, Answer::request,
            PacketFields.stringUtf8(64), Answer::op,
            PacketFields.stringUtf8(MOST_CHARACTERS), Answer::body,
            Answer::new);

        @Override
        public Type<? extends PlayPayload> type() {
            return TYPE;
        }
    }

    public static void register(PlayChannel channel) {
        channel.toServer(Ask.TYPE, Ask.STREAM_CODEC, (packet, player) -> DistrictDesk.asked(player, packet));
        channel.toClient(Answer.TYPE, Answer.STREAM_CODEC, packet -> ClientDistricts.answered(packet));
    }
}
