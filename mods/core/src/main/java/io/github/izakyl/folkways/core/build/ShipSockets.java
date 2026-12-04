package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.build.draft.HullWorld;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** The sockets modules built aboard a ship recorded with {@code socket:<type>} labels, in its stored cells. */
final class ShipSockets {

    private ShipSockets() {
    }

    static void install() {
        HullWorld.recorded(ShipSockets::recorded);
    }

    static List<HullSocket> recorded(Level level, UUID frame) {
        if (!(level instanceof ServerLevel server)) {
            return List.of();
        }
        List<HullSocket> found = new ArrayList<>();
        for (var colony : Colonies.all(server.getServer())) {
            for (Building building : Buildings.all(colony)) {
                if (building.anchor().realm().equals(new Realm.Frame(frame))) {
                    found.addAll(of(server, building));
                }
            }
        }
        return List.copyOf(found);
    }

    /** The sockets one building aboard a ship marked, where the level stores them. */
    static List<HullSocket> of(ServerLevel level, Building building) {
        if (!(building.anchor().realm() instanceof Realm.Frame(UUID frame))) {
            return List.of();
        }
        var space = WorldSpaces.frame(level, frame);
        if (space.isEmpty()) {
            return List.of();
        }
        Map<String, List<BlockPos>> marks = building.marks().cells().entrySet().stream()
            .filter(entry -> HullSocket.ofLabel(entry.getKey()).isPresent())
            .collect(Collectors.toMap(Map.Entry::getKey,
                entry -> entry.getValue().stream().map(space.get()::storage).toList()));
        if (marks.isEmpty()) {
            return List.of();
        }
        Set<BlockPos> own = new HashSet<>();
        for (BlockPos cell : building.cells()) {
            BlockPos stored = space.get().storage(cell);
            if (level.isLoaded(stored) && !level.getBlockState(stored).isAir()) {
                own.add(stored);
            }
        }
        // A built module's sockets face out of its own blocks, whatever connector has since been laid against them.
        return HullSocket.labelled(marks, own, at -> true);
    }
}
