package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.RoutineCards;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities.RuntimeFacility;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/** A pattern opts individual blocks into Control with the facility label, also aboard moving structures. */
final class SignalFacilities {
    private SignalFacilities() {
    }

    static List<RuntimeFacility> loaded(MinecraftServer server, Colony colony) {
        List<RuntimeFacility> facilities = new ArrayList<>();
        for (var building : Buildings.all(colony)) {
            var stations = building.marks().cells().entrySet().stream()
                .filter(mark -> mark.getKey().startsWith("label:"))
                .filter(mark -> mark.getKey().equals("label:facility")
                    || Controls.signalLabel(mark.getKey().substring("label:".length())))
                .flatMap(mark -> mark.getValue().stream()).distinct().toList();
            for (var cell : stations) {
                var at = building.anchor().at(cell);
                var level = at.level(server).orElse(null);
                if (level == null || !level.isLoaded(at.block(level))) {
                    continue;
                }
                UUID id = UUID.nameUUIDFromBytes((building.id() + "/signal/" + cell.asLong())
                    .getBytes(StandardCharsets.UTF_8));
                RoutineCards.signals(level, at, id, "signal_" + id).ifPresent(definition -> {
                    var title = level.getBlockState(at.block(level)).getBlock().getName();
                    facilities.add(new RuntimeFacility(definition, title, Visibility.SHOWN, List.of(), Optional.empty()));
                });
            }
        }
        return facilities;
    }
}
