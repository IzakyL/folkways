package io.github.izakyl.folkways.core.plan.internal;

import io.github.izakyl.folkways.core.travel.api.Island;
import io.github.izakyl.folkways.core.travel.internal.Ways;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

// A store or job is reached at its stands, which may belong to different components. An unexplored
// destination must still reach the journey query: that query is what asks roaming to explore it.
final class Islands {

    private record Footings(Set<Island> known, boolean pending) {
    }

    private final Ways ways;
    private final Map<Collection<Stand>, Footings> tags = new HashMap<>();

    Islands(Ways ways) {
        this.ways = ways;
    }

    boolean local(WorldPos at, WorldPos goal) {
        Island here = ways.island(at);
        Island there = ways.island(goal);
        return here == null || there == null || here.equals(there);
    }

    // Stands are immutable and shared by the stock snapshot. Tag each set once per planning round.
    Set<Island> at(Collection<Stand> stands, WorldPos fallback) {
        if (stands == null || stands.isEmpty()) {
            Island island = ways.island(fallback);
            return island == null ? Set.of() : Set.of(island);
        }
        return footings(stands).known();
    }

    private Footings footings(Collection<Stand> stands) {
        return tags.computeIfAbsent(stands, cells -> {
            Set<Island> found = new HashSet<>();
            boolean pending = false;
            for (Stand stand : cells) {
                Island island = ways.island(stand.cell());
                if (island != null) {
                    found.add(island);
                } else {
                    pending = true;
                }
            }
            return new Footings(Set.copyOf(found), pending);
        });
    }

    // One known stand on another island does not rule out the rest of a job's footings.
    // Tours checks the individual stand before placing work.
    boolean mayReach(WorldPos at, Collection<Stand> stands, WorldPos fallback) {
        if (stands == null || stands.isEmpty()) {
            return local(at, fallback);
        }
        Footings options = footings(stands);
        return options.pending() || local(at, options.known());
    }

    boolean local(WorldPos at, Collection<Stand> stands, WorldPos fallback) {
        return local(at, at(stands, fallback));
    }

    boolean local(WorldPos at, Set<Island> scope) {
        Island here = ways.island(at);
        return here == null || scope.isEmpty() || scope.contains(here);
    }

    // Unexplored stands on either side keep the pair open: ruled out, no journey would ever ask to explore them.
    boolean connected(Collection<Stand> from, WorldPos source, Collection<Stand> to, WorldPos destination) {
        return pending(from) || pending(to) || overlap(at(from, source), at(to, destination));
    }

    private boolean pending(Collection<Stand> stands) {
        return stands != null && !stands.isEmpty() && footings(stands).pending();
    }

    static boolean overlap(Set<Island> from, Set<Island> to) {
        return from.isEmpty() || to.isEmpty() || !Collections.disjoint(from, to);
    }
}
