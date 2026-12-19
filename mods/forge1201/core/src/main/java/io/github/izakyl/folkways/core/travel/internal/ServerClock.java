package io.github.izakyl.folkways.core.travel.internal;

import net.minecraft.server.MinecraftServer;

final class ServerClock {
    private ServerClock() {
    }

    static long nextTickNanos(MinecraftServer server) {
        return server.getNextTickTime() * 1_000_000L;
    }
}
