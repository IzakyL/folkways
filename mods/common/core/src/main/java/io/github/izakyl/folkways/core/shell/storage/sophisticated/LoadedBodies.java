package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.shell.GearEvents;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Loaded bodies, including residents not yet assigned to a colony. */
final class LoadedBodies {

    private static final Map<ServerLevel, Map<Entity, Body>> LEVELS = new IdentityHashMap<>();

    private LoadedBodies() {
    }

    static void install() {
        GearEvents.afterJoin((level, entity) -> Bodies.of(entity).ifPresent(body ->
            LEVELS.computeIfAbsent(level, ignored -> new IdentityHashMap<>()).put(entity, body)));
        WorldEvents.onLeave(LoadedBodies::left);
        WorldEvents.onUnload(LEVELS::remove);
    }

    static Collection<Body> in(ServerLevel level) {
        var bodies = LEVELS.get(level);
        return bodies == null ? List.of() : bodies.values();
    }

    private static void left(ServerLevel level, Entity entity) {
        var bodies = LEVELS.get(level);
        if (bodies != null) {
            bodies.remove(entity);
            if (bodies.isEmpty()) {
                LEVELS.remove(level);
            }
        }
    }
}
