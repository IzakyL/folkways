package io.github.izakyl.folkways.core.base;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.server.MinecraftServer;

/** Forge 1.20.1 dispatches server ticks even when Blockwright has paused the world. */
final class SimulationClock {
    private static final MethodHandle ADVANCES = findClock();

    private SimulationClock() {
    }

    static boolean advances(MinecraftServer server) {
        if (ADVANCES == null) {
            return true;
        }
        try {
            return (boolean) ADVANCES.invokeExact(server);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Cannot read Blockwright simulation clock", e);
        }
    }

    // Bind once without linking the optional agent. Its per-tick flag also covers single steps and sprints.
    private static MethodHandle findClock() {
        try {
            Class<?> clock = Class.forName("dev.blockwright.api.LegacyTicks");
            var lookup = MethodHandles.publicLookup();
            var of = lookup.findStatic(clock, "of", MethodType.methodType(clock, MinecraftServer.class));
            var running = lookup.findVirtual(clock, "runsNormally", MethodType.methodType(boolean.class));
            return MethodHandles.filterReturnValue(of, running);
        } catch (ClassNotFoundException absent) {
            return null;
        } catch (ReflectiveOperationException incompatible) {
            throw new IllegalStateException("Incompatible Blockwright simulation clock", incompatible);
        }
    }
}
