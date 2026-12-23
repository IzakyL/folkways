package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.facility.api.RoutineCards;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities.RuntimeFacility;
import io.github.izakyl.folkways.core.world.api.BlockLinks;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Blocks whose signals get their own card: those a pattern labels, and those linked to a typewriter aboard a ship. */
final class SignalFacilities {
    private SignalFacilities() {
    }

    static List<RuntimeFacility> loaded(MinecraftServer server, Colony colony) {
        List<RuntimeFacility> facilities = new ArrayList<>();
        Set<WorldPos> shown = new HashSet<>();
        for (var building : Buildings.all(colony)) {
            for (var cell : building.marks().stations()) {
                var at = building.anchor().at(cell);
                var level = at.level(server).orElse(null);
                if (level != null && level.isLoaded(at.block(level)) && shown.add(at)) {
                    station(level, at, building.id() + "/signal/" + cell.asLong()).ifPresent(facilities::add);
                }
            }
        }
        BlockLinks.linker().ifPresent(linker -> {
            for (ServerLevel level : server.getAllLevels()) {
                linker.hubs(level).forEach((hub, links) -> {
                    if (!(WorldSpaces.at(level, hub).realm() instanceof Realm.Frame ship)
                            || !RuntimeFacilities.works(colony, ship)) {
                        return;
                    }
                    for (var link : links) {
                        var at = WorldSpaces.at(level, link);
                        if (level.isLoaded(link) && shown.add(at)) {
                            station(level, at, ship.structure() + "/signal/" + at.cell().asLong())
                                .ifPresent(facilities::add);
                        }
                    }
                });
            }
        });
        return facilities;
    }

    private static Optional<RuntimeFacility> station(ServerLevel level, WorldPos at, String key) {
        UUID id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        return RoutineCards.signals(level, at, id, "signal_" + id).map(definition -> {
            var block = level.getBlockState(at.block(level)).getBlock();
            // A console may go by what it works rather than by its own name.
            String works = block.getDescriptionId() + ".facility";
            var title = Language.getInstance().has(works) ? Component.translatable(works) : block.getName();
            return new RuntimeFacility(definition, title, Visibility.SHOWN, List.of(), Optional.empty());
        });
    }
}
