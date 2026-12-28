package io.github.izakyl.folkways.core.base;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

final class GameVersion {
    private GameVersion() {
    }

    static boolean runsNormally(MinecraftServer server) {
        return server.tickRateManager().runsNormally();
    }

    static String componentJson(Component text, RegistryAccess registries) {
        return Component.Serializer.toJson(text, registries);
    }
}
