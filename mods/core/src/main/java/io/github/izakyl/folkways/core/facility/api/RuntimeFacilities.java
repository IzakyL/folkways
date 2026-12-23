package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Stances;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Definitions anchored on loaded entities or structures, supplied by the owners of their controls. */
public final class RuntimeFacilities {

    private static final List<BiFunction<Colony, Entity, Optional<RuntimeFacility>>> SOURCES = new ArrayList<>();

    private static final List<BiFunction<MinecraftServer, Colony, List<RuntimeFacility>>> STRUCTURES = new ArrayList<>();

    public static void registerStructures(BiFunction<MinecraftServer, Colony, List<RuntimeFacility>> source) {
        STRUCTURES.add(source);
    }

    private RuntimeFacilities() {
    }

    @FunctionalInterface
    public interface Accepted {
        void run(ServerPlayer player, String routine);
    }

    /**
     * A runtime facility can have its own crew and a selection outline larger than the blocks it owns.
     * Continuous operation keeps the crew on duty after the routine that started it has finished.
     */
    public record RuntimeFacility(FacilityDefinition facility, Component title, Visibility visibility, List<Stances.Seat> seats,
                                Optional<Accepted> accepted, Optional<Crew> crew,
                                Optional<FacilityExtent> selection, boolean operating) {

        public RuntimeFacility(FacilityDefinition facility, Component title, Visibility visibility, List<Stances.Seat> seats,
                Optional<Accepted> accepted, Optional<Crew> crew) {
            this(facility, title, visibility, seats, accepted, crew, Optional.empty(), false);
        }

        public RuntimeFacility {
            facility = facility.withVisibility(visibility);
            seats = List.copyOf(seats);
        }

        public RuntimeFacility(FacilityDefinition facility, Component title, Visibility visibility, List<Stances.Seat> seats,
                Optional<Accepted> accepted) {
            this(facility, title, visibility, seats, accepted, Optional.empty());
        }
    }

    public static void register(BiFunction<Colony, Entity, Optional<RuntimeFacility>> source) {
        SOURCES.add(source);
    }

    /** A colony works a ship once it has taken in a block aboard it. */
    public static boolean works(Colony colony, Realm.Frame ship) {
        return colony.claims().stream().flatMap(claim -> claim.what().cells().stream())
            .anyMatch(cell -> cell.realm().equals(ship));
    }

    static boolean hasSources() {
        return !SOURCES.isEmpty() || !STRUCTURES.isEmpty();
    }

    static Map<String, RuntimeFacility> loaded(MinecraftServer server, Colony colony) {
        Map<String, RuntimeFacility> facilities = new LinkedHashMap<>();
        for (var source : STRUCTURES) {
            for (var definition : source.apply(server, colony)) {
                facilities.putIfAbsent(definition.facility().name(), definition);
            }
        }
        if (SOURCES.isEmpty()) {
            return facilities;
        }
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
