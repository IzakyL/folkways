package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Loaded bodies, including residents not yet assigned to a colony. */
final class LoadedBodies {

    private static final Map<ServerLevel, Map<Entity, Body>> LEVELS = new IdentityHashMap<>();

    private LoadedBodies() {
    }

    static void install() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LoadedBodies::joined);
        NeoForge.EVENT_BUS.addListener(LoadedBodies::left);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> LEVELS.remove(event.getLevel()));
    }

    static Collection<Body> in(ServerLevel level) {
        var bodies = LEVELS.get(level);
        return bodies == null ? List.of() : bodies.values();
    }

    private static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !event.isCanceled()) {
            Bodies.of(event.getEntity()).ifPresent(body ->
                LEVELS.computeIfAbsent(level, ignored -> new IdentityHashMap<>()).put(event.getEntity(), body));
        }
    }

    private static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var bodies = LEVELS.get(level);
            if (bodies != null) {
                bodies.remove(event.getEntity());
                if (bodies.isEmpty()) {
                    LEVELS.remove(level);
                }
            }
        }
    }
}
