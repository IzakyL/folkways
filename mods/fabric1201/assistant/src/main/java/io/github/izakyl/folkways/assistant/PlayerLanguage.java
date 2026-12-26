package io.github.izakyl.folkways.assistant;

import net.minecraft.server.level.ServerPlayer;

public interface PlayerLanguage {
    String folkways$language();

    static String of(ServerPlayer player) {
        return player.connection instanceof PlayerLanguage connection ? connection.folkways$language() : "en_us";
    }
}
