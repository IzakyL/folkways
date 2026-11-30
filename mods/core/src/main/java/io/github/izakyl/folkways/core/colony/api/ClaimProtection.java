package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** Extensions that expect a missing held block to be restored. */
public final class ClaimProtection {

    @FunctionalInterface
    public interface Source {
        boolean restores(MinecraftServer server, Colony colony, WorldPos cell, ResourceLocation block);
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private ClaimProtection() {
    }

    public static Runnable register(Source source) {
        SOURCES.add(source);
        return () -> SOURCES.remove(source);
    }

    public static boolean restores(MinecraftServer server, Colony colony, WorldPos cell, ResourceLocation block) {
        return block != null && SOURCES.stream().anyMatch(source -> source.restores(server, colony, cell, block));
    }
}
