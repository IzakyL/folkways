package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Resident;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

public final class Residents {

    private Residents() {
    }

    public static List<Body> of(Colony colony, MinecraftServer server) {
        Map<UUID, Body> found = new LinkedHashMap<>();
        for (Resident resident : colony.residents()) {
            anywhere(server, resident.id()).ifPresent(body -> found.put(resident.id(), body));
        }
        return List.copyOf(found.values());
    }

    public static Optional<Body> of(Colony colony, MinecraftServer server, UUID resident) {
        for (Resident named : colony.residents()) {
            if (named.id().equals(resident)) {
                return anywhere(server, resident);
            }
        }
        return Optional.empty();
    }

    /** What a resident is called, or is to be called in a trial that renames it. */
    public static Component name(Colony colony, Body body) {
        return (colony instanceof Trial trial ? trial.called(body.id()) : Optional.<Component>empty())
            .orElseGet(() -> body.mob().getDisplayName());
    }

    /** The same for one that may not be loaded, which goes by the head of its id. */
    public static Component name(Colony colony, MinecraftServer server, UUID resident) {
        return of(colony, server, resident).map(body -> name(colony, body))
            .orElseGet(() -> Component.literal(resident.toString().substring(0, 8)));
    }

    private static Optional<Body> anywhere(MinecraftServer server, UUID resident) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(resident);
            if (entity != null) {
                return Bodies.of(entity);
            }
        }
        return Optional.empty();
    }
}
