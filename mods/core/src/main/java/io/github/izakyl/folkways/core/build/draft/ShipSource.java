package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import net.starlark.java.eval.Starlark;

/** One anchored origin per connected group. The other origins follow their port constraints. */
public final class ShipSource {
    private ShipSource() {
    }

    public static String write(ShipAssembly assembly) {
        Map<UUID, List<UUID>> adjacent = new HashMap<>();
        for (var join : assembly.joins()) {
            adjacent.computeIfAbsent(join.first().room(), id -> new ArrayList<>()).add(join.second().room());
            adjacent.computeIfAbsent(join.second().room(), id -> new ArrayList<>()).add(join.first().room());
        }
        var text = new StringBuilder("accepts = [\"zone\"]\n\ndef draw(site):\n");
        Map<UUID, String> names = new HashMap<>();
        Set<UUID> seen = new HashSet<>();
        StringJoiner shapes = new StringJoiner(", ");
        for (var room : assembly.rooms()) {
            String name = "room_" + (names.size() + 1);
            names.put(room.id(), name);
            shapes.add(name);
            text.append("    ").append(name).append(" = room(").append(Starlark.repr(room.pattern().toString()))
                .append(", id = ").append(Starlark.repr(room.id().toString()));
            if (seen.add(room.id())) {
                text.append(", at = ").append(Starlark.repr(Point.of(room.origin())));
                var queue = new ArrayDeque<UUID>();
                queue.add(room.id());
                while (!queue.isEmpty()) {
                    for (UUID next : adjacent.getOrDefault(queue.remove(), List.of())) {
                        if (seen.add(next)) {
                            queue.add(next);
                        }
                    }
                }
            }
            text.append(", turn = ").append(room.rotation().ordinal())
                .append(", knobs = ").append(DesignSource.knobs(room.knobs())).append(")\n");
        }
        int number = 0;
        for (var join : assembly.joins()) {
            String name = "link_" + (++number);
            shapes.add(name);
            text.append("    ").append(name).append(" = attach(").append(names.get(join.first().room()))
                .append(", ").append(Starlark.repr(join.first().port())).append(", ")
                .append(names.get(join.second().room())).append(", ")
                .append(Starlark.repr(join.second().port())).append(")\n");
        }
        return assembly.rooms().isEmpty() ? text.append("    return []\n").toString()
            : text.append("    return route([").append(shapes).append("])\n").toString();
    }
}
