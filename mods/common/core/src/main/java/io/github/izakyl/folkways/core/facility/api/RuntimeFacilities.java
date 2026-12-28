package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.facility.api.control.Control;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Definitions anchored on loaded entities, supplied by the owners of their controls. */
public final class RuntimeFacilities {

    private static final List<BiFunction<Colony, Entity, Optional<RuntimeFacility>>> SOURCES = new ArrayList<>();

    private RuntimeFacilities() {
    }

    public record RuntimeFacility(FacilityDefinition facility, Component title, Visibility visibility,
                                  List<Stances.Seat> seats, Optional<Crew> crew) {
        public RuntimeFacility {
            facility = facility.withVisibility(visibility);
            seats = List.copyOf(seats);
        }

        /**
         * The same parts as a prefab facility: operated by these routines, each started by hand, from this card. A
         * hidden one has no mark of its own, for a body that is already a unit of the command view.
         */
        public RuntimeFacility operated(Map<String, Routine.Use> routines, Card card, Visibility visibility) {
            Map<String, FacilityDefinition.Switch> switches = new LinkedHashMap<>();
            routines.keySet().forEach(name ->
                switches.put(name, new FacilityDefinition.Switch(new Trigger.Manual(name), true)));
            return new RuntimeFacility(new FacilityDefinition(facility.id(), facility.anchor(), facility.controls(),
                routines, Map.of(), Map.of(), facility.name(), facility.extent(), card, List.of(), switches,
                Optional.empty(), List.of()), title, visibility, seats, crew);
        }
    }

    /**
     * The loaded vehicle supplies a parts list. An authored facility can bind those entities to a card, or the
     * integration can {@linkplain RuntimeFacility#operated operate} them as a prefab.
     */
    public static RuntimeFacility vehicle(UUID id, String name, Component title, WorldPos anchor,
            Map<String, Control> controls, Collection<UUID> bodies, List<Stances.Seat> seats, Optional<Crew> crew) {
        Map<String, FacilityDefinition.Placed> parts = new LinkedHashMap<>();
        controls.forEach((key, control) -> {
            if (anchor.sameRealm(control.anchor())) {
                parts.put(key, new FacilityDefinition.Placed(control.anchor().cell().subtract(anchor.cell()),
                    control.part(), Optional.empty(), control.entityId()));
            }
        });
        var elements = new LinkedHashSet<FacilityExtent.Element>();
        bodies.forEach(body -> elements.add(new FacilityExtent.Entity(body)));
        var definition = new FacilityDefinition(id, anchor, parts, Map.of(), Map.of(), Map.of(), name,
            new FacilityExtent(elements), Card.EMPTY, List.of(), Map.of(), Optional.empty(), List.of());
        return new RuntimeFacility(definition, title, Visibility.HIDDEN, seats, crew);
    }

    public static void register(BiFunction<Colony, Entity, Optional<RuntimeFacility>> source) {
        SOURCES.add(source);
    }

    static boolean hasSources() {
        return !SOURCES.isEmpty();
    }

    static Map<String, RuntimeFacility> loaded(MinecraftServer server, Colony colony) {
        if (SOURCES.isEmpty()) {
            return Map.of();
        }
        Map<String, RuntimeFacility> facilities = new LinkedHashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity.isAlive()) {
                    for (var source : SOURCES) {
                        source.apply(colony, entity).ifPresent(definition ->
                            facilities.putIfAbsent(definition.facility().name(), definition));
                    }
                }
            }
        }
        return facilities;
    }
}
