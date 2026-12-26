package io.github.izakyl.folkways.core.facility.api.linkage;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

public final class Linkages {
    private static final Map<ResourceLocation, ElementAdapter> ADAPTERS = new LinkedHashMap<>();

    private Linkages() {
    }

    public static synchronized void register(ResourceLocation id, ElementAdapter adapter) {
        if (ADAPTERS.putIfAbsent(id, adapter) != null) {
            throw new IllegalStateException("Duplicate linkage adapter " + id);
        }
    }

    public static Optional<Linkage.Element> describe(ServerLevel level, BlockPos position, BlockPos incoming) {
        for (var adapter : ADAPTERS.values()) {
            var element = adapter.describe(level, position, incoming);
            if (element.isPresent()) {
                return element;
            }
        }
        return Optional.empty();
    }
}
