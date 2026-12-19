package io.github.izakyl.folkways.core.travel.internal;

import net.minecraft.server.MinecraftServer;

final class ServerClock {
    private ServerClock() {
    }

    static long nextTickNanos(MinecraftServer server) {
        // During /tick sprint vanilla sets the deadline to the start of this tick.
        // Keep the normal per-tick allowance so inventory and pathfinding can still advance.
        var rate = server.tickRateManager();
        long deadline = server.getNextTickTime();
        return rate.isSprinting() ? deadline + rate.nanosecondsPerTick() : deadline;
    }
}
