package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/**
 * Where a colony's residents live, as the modules that house them tell it: each resident and the cell of the bed or
 * berth that is theirs. Core houses no one itself; a module that keeps residents' beds registers its own reading, and
 * readers such as a district's card count who lives where from it. Nothing here is kept.
 */
public final class Homes {

    private static final Map<ResourceLocation, Function<Colony, Map<UUID, WorldPos>>> SOURCES =
        new ConcurrentHashMap<>();

    private Homes() {
    }

    /** Sets the owner's reading of where the colony's residents live, replacing any it set before. */
    public static void register(ResourceLocation owner, Function<Colony, Map<UUID, WorldPos>> source) {
        SOURCES.put(owner, source);
    }

    /** Every resident with a home, and where it is; a resident told by two modules keeps the first. */
    public static Map<UUID, WorldPos> of(Colony colony) {
        Map<UUID, WorldPos> homes = new LinkedHashMap<>();
        SOURCES.values().forEach(source -> source.apply(colony).forEach(homes::putIfAbsent));
        return homes;
    }
}
