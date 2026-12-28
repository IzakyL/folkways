package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.card.client.ClientCards;
import io.github.izakyl.folkways.core.card.client.ClientGroups;

public final class CardNetwork {
    private CardNetwork() {
    }

    public static void register(PlayChannel channel) {
        channel.toServer(CardWatch.TYPE, CardWatch.STREAM_CODEC, (packet, player) -> CardSync.watch(player, packet));
        channel.toServer(CardPress.TYPE, CardPress.STREAM_CODEC,
            (packet, player) -> Packets.sendToPlayer(player, CardPackets.press(player, packet)));
        channel.toServer(GroupPress.TYPE, GroupPress.STREAM_CODEC,
            (packet, player) -> Packets.sendToPlayer(player, CardPackets.press(player, packet)));
        channel.toClient(GroupReply.TYPE, GroupReply.STREAM_CODEC, packet -> ClientGroups.accept(packet));
        channel.toClient(CardPoints.TYPE, CardPoints.STREAM_CODEC, packet -> ClientCards.accept(packet));
        channel.toClient(CardStatus.TYPE, CardStatus.STREAM_CODEC, packet -> ClientCards.accept(packet));
        channel.toClient(CardReply.TYPE, CardReply.STREAM_CODEC, packet -> ClientCards.accept(packet));
        channel.toClient(CardOpen.TYPE, CardOpen.STREAM_CODEC, packet -> ClientCards.accept(packet));
    }
}
