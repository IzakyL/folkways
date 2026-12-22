package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.BlockLinks;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The wireless controls of a ship's modules, joined through the same port as the links state path. */
final class ShipTerminals {

    private ShipTerminals() {
    }

    static List<BlockPos> marked(Building building, String label, WorldSpaces.Frame frame) {
        return building.marks().cells().getOrDefault("label:" + label, List.of()).stream()
            .map(frame::storage).toList();
    }

    static boolean hasMarks(Building building) {
        return building.marks().cells().containsKey("label:helm")
            || building.marks().cells().containsKey("label:terminal")
            || !building.marks().stations().isEmpty();
    }

    private static List<BlockPos> markedTargets(Building building, WorldSpaces.Frame frame) {
        List<BlockPos> targets = new ArrayList<>(marked(building, "terminal", frame));
        building.marks().stations().stream().map(frame::storage).forEach(targets::add);
        return targets;
    }

    static void completed(Colony colony, ServerLevel level, Building building) {
        if (!(building.anchor().realm() instanceof Realm.Frame realm) || !hasMarks(building)) {
            return;
        }
        var frame = WorldSpaces.frame(level, realm.structure());
        var port = BlockLinks.linker();
        if (frame.isEmpty() || port.isEmpty()) {
            return;
        }
        var space = frame.get();
        var linker = port.get();
        Map<BlockPos, List<BlockPos>> helms = new LinkedHashMap<>();
        for (var owner : Colonies.all(level.getServer())) {
            for (Building other : Buildings.all(owner)) {
                if (other.anchor().realm().equals(realm)) {
                    for (BlockPos helm : marked(other, "helm", space)) {
                        linker.links(level, helm).ifPresent(links -> helms.put(helm, links));
                    }
                }
            }
        }
        Set<BlockPos> bound = bound(level, space);
        helms.values().forEach(bound::addAll);
        List<BlockPos> targets = markedTargets(building, space);
        if (marked(building, "helm", space).stream().anyMatch(helms::containsKey)) {
            for (Building other : Buildings.all(colony)) {
                if (other.anchor().realm().equals(realm)) {
                    targets.addAll(markedTargets(other, space));
                }
            }
        }
        for (BlockPos target : targets) {
            if (bound.contains(target)) {
                continue;
            }
            helms.keySet().stream().filter(helm -> linker.refusal(level, helm, target).isEmpty())
                .min(Comparator.<BlockPos>comparingDouble(target::distSqr).thenComparing(Comparator.naturalOrder()))
                .ifPresent(helm -> {
                    List<BlockPos> links = new ArrayList<>(helms.get(helm));
                    links.add(target);
                    linker.link(level, helm, links);
                    linker.links(level, helm).ifPresent(updated -> {
                        helms.put(helm, updated);
                        bound.addAll(updated);
                    });
                });
        }
    }

    /** Linked targets of every loaded hub in this frame, including links made by hand. */
    static Set<BlockPos> bound(ServerLevel level, WorldSpaces.Frame frame) {
        Set<BlockPos> bound = new HashSet<>();
        BlockLinks.linker().ifPresent(linker -> linker.hubs(level).keySet().forEach(hub -> {
            if (WorldSpaces.containing(level, hub).map(WorldSpaces.Frame::id).filter(frame.id()::equals).isPresent()) {
                linker.links(level, hub).ifPresent(bound::addAll);
            }
        }));
        return bound;
    }
}
