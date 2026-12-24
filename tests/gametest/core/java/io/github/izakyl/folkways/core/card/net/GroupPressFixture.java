package io.github.izakyl.folkways.core.card.net;

import net.minecraft.server.level.ServerPlayer;

public final class GroupPressFixture {
    private GroupPressFixture() {
    }

    public static GroupReply press(ServerPlayer player, GroupPress packet) {
        return CardPackets.press(player, packet);
    }
}
