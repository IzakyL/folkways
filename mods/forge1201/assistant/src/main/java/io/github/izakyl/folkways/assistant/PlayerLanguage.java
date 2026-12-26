package io.github.izakyl.folkways.assistant;

import net.minecraft.server.level.ServerPlayer;

final class PlayerLanguage {
    private PlayerLanguage() {
    }

    static String of(ServerPlayer player) {
        return player.getLanguage();
    }
}
