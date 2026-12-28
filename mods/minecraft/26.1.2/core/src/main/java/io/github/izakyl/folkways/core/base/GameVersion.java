package io.github.izakyl.folkways.core.base;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;

final class GameVersion {
    private GameVersion() {
    }

    static boolean runsNormally(MinecraftServer server) {
        return server.tickRateManager().runsNormally();
    }

    static String componentJson(Component text, RegistryAccess registries) {
        return ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), text)
            .getOrThrow().toString();
    }
}
