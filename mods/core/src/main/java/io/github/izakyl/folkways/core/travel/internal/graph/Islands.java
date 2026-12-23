package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.travel.api.Island;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Immutable connectivity for a publication, shared when only feet or fares change. */
final class Islands {

    // Five normal freeze intervals. Keep retired connections out of the actual journey graph.
    static final long GRACE = 100;
    private static final int MOST_LOOKUPS = 16_384;
    private static final Island UNKNOWN = new Island(-1);

    private record Region(Waypoints.Net net, int offset) {
        int near(long cell) {
            int vertex = net.near(cell);
            return vertex < 0 ? -1 : offset + vertex;
        }
    }

    private record Split(int a, int b) {
    }

    private record Bridge(Island a, Island b, long until) {
    }

    private record Pending(Island island, long until) {
    }

    private final Map<Realm, List<Region>> regions = new LinkedHashMap<>();
    private final Island[] raw;
    private final Map<Island, Island> visible = new HashMap<>();
    private final Set<Bridge> bridges = new HashSet<>();
    // Exploration reaches a colony's ground in patches. A new patch is unknown until it has had time to join.
    private final Map<Island, Long> young = new HashMap<>();
    private final Map<WorldPos, Pending> recent = new HashMap<>();
    private final Map<WorldPos, Pending> missing = new HashMap<>();
    private final Map<WorldPos, Island> observed = new ConcurrentHashMap<>();
    private long serial;
    private long expires = Long.MAX_VALUE;
    private final long revision;

    Islands(Map<Tract, Waypoints.Net> nets, List<Crossing> crossings, Islands old, long now) {
        int[] part = components(nets, crossings);
        raw = new Island[part.length];
        serial = old == null ? 0 : old.serial;
        Map<Island, Integer> heirs = new HashMap<>();
        Set<Split> splits = new HashSet<>();
        if (old != null) {
            inherit(old, part, heirs, splits);
        }
        for (int i = 0; i < part.length; i++) {
            int root = part[i];
            if (raw[root] == null) {
                raw[root] = new Island(++serial);
                if (old != null) {
                    young.put(raw[root], now + GRACE);
                }
            }
            raw[i] = raw[root];
        }
        if (old != null) {
            // Ground split off known ground is not new. It is as young as what it split from.
            for (Split split : splits) {
                if (young.containsKey(raw[split.b()])) {
                    young.put(raw[split.b()], old.young.getOrDefault(raw[split.a()], now));
                }
            }
            old.young.forEach((id, until) -> {
                Integer heir = heirs.get(id);
                if (heir != null && raw[heir].equals(id)) {
                    young.put(id, until);
                }
            });
            young.values().removeIf(until -> until <= now);
            young.values().forEach(until -> expires = Math.min(expires, until));
        }

        // Only actual splits create bridges. Subsequent freezes compare raw components, so growth
        // elsewhere cannot prolong a split and a restored crossing cancels its timer immediately.
        Map<Island, Integer> roots = new HashMap<>();
        for (int i = 0; i < part.length; i++) {
            if (i == part[i]) {
                roots.put(raw[i], i);
            }
        }
        for (Split split : splits) {
            bridges.add(new Bridge(raw[split.a()], raw[split.b()], now + GRACE));
        }
        if (old != null) {
            for (Bridge bridge : old.bridges) {
                Integer a = heirs.get(bridge.a());
                Integer b = heirs.get(bridge.b());
                if (bridge.until() > now && a != null && b != null && !a.equals(b)) {
                    bridges.add(new Bridge(raw[a], raw[b], bridge.until()));
                }
            }
        }
        for (Bridge bridge : bridges) {
            Waypoints.join(part, roots.get(bridge.a()), roots.get(bridge.b()));
            expires = Math.min(expires, bridge.until());
        }
        Map<Integer, Island> oldest = new HashMap<>();
        roots.forEach((id, vertex) -> oldest.merge(Waypoints.root(part, vertex), id, Islands::older));
        roots.forEach((id, vertex) -> visible.put(id, oldest.get(Waypoints.root(part, vertex))));
        if (old == null) {
            revision = visible.isEmpty() ? 0 : 1;
        } else {
            // Carry recent planner lookups across intervening freezes. Once the position loses
            // its footing, repeated lookups must not extend its deadline.
            old.missing.forEach((pos, held) -> {
                if (held.until() > now && locate(pos) == null) {
                    hold(pos, held.island(), held.until(), heirs);
                }
            });
            old.recent.forEach((pos, held) -> {
                if (held.until() > now && !old.observed.containsKey(pos)) {
                    retain(pos, held.island(), held.until(), heirs, now);
                }
            });
            old.observed.forEach((pos, id) -> {
                if (id != UNKNOWN) {
                    retain(pos, id, now + GRACE, heirs, now);
                }
            });
            boolean changed = !old.known().equals(known())
                || !missing.keySet().containsAll(old.missing.keySet())
                || old.observed.entrySet().stream().anyMatch(entry ->
                    old.shown(entry.getValue()) == null && shown(locate(entry.getKey())) != null);
            revision = old.revision + (changed ? 1 : 0);
        }
    }

    private Set<Island> known() {
        Set<Island> known = new HashSet<>(visible.values());
        known.removeAll(young.keySet());
        return known;
    }

    private Island shown(Island id) {
        if (id == null || id == UNKNOWN) {
            return null;
        }
        Island seen = visible.getOrDefault(id, id);
        return young.containsKey(seen) ? null : seen;
    }

    private static Island older(Island a, Island b) {
        return a.id() < b.id() ? a : b;
    }

    private int[] components(Map<Tract, Waypoints.Net> nets, List<Crossing> crossings) {
        int[] part = new int[nets.values().stream().mapToInt(net -> net.cells().length).sum()];
        Map<Tract, Region> byTract = new HashMap<>();
        Set<Sort> sorts = new HashSet<>();
        int offset = 0;
        for (var entry : nets.entrySet()) {
            Tract tract = entry.getKey();
            Waypoints.Net net = entry.getValue();
            Region region = new Region(net, offset);
            byTract.put(tract, region);
            sorts.add(tract.sort());
            List<Region> here = regions.computeIfAbsent(tract.realm(), ignored -> new ArrayList<>());
            for (int i = 0; i < net.cells().length; i++) {
                part[offset + i] = offset + net.part()[i];
            }
            // A strike suspends routing along a link. It is still part of the island until retired.
            if (net.debug().size() != net.to().length) {
                for (Waypoints.DebugLink link : net.debug()) {
                    Waypoints.join(part, offset + link.from(), offset + link.to());
                }
            }
            // A footing shared by two locomotion sorts is one place in the colony.
            for (Region other : here) {
                joinShared(part, region, other);
                joinShared(part, other, region);
            }
            here.add(region);
            offset += net.cells().length;
        }
        for (Sort sort : sorts) {
            for (Crossing crossing : crossings) {
                IntArrayList boarding = vertices(byTract, sort, crossing.hop().boarding().cells());
                IntArrayList landing = vertices(byTract, sort, crossing.hop().landing().cells());
                if (!boarding.isEmpty() && !landing.isEmpty()) {
                    int anchor = boarding.getInt(0);
                    boarding.forEach((int vertex) -> Waypoints.join(part, anchor, vertex));
                    landing.forEach((int vertex) -> Waypoints.join(part, anchor, vertex));
                }
            }
        }
        for (int i = 0; i < part.length; i++) {
            part[i] = Waypoints.root(part, i);
        }
        return part;
    }

    private static void joinShared(int[] part, Region region, Region other) {
        long[] cells = region.net().cells();
        for (int i = 0; i < cells.length; i++) {
            int shared = other.net().reaching(cells[i]);
            if (shared >= 0) {
                Waypoints.join(part, region.offset() + i, other.offset() + shared);
            }
        }
    }

    private static IntArrayList vertices(Map<Tract, Region> regions, Sort sort, Set<WorldPos> cells) {
        IntArrayList vertices = new IntArrayList();
        for (WorldPos cell : cells) {
            Region region = regions.get(new Tract(sort, cell.realm()));
            int vertex = region == null ? -1 : region.near(cell.cell().asLong());
            if (vertex >= 0) {
                vertices.add(vertex);
            }
        }
        return vertices;
    }

    private void inherit(Islands old, int[] part, Map<Island, Integer> heirs, Set<Split> splits) {
        for (var entry : regions.entrySet()) {
            for (Region region : entry.getValue()) {
                for (Region before : old.regions.getOrDefault(entry.getKey(), List.of())) {
                    long[] cells = region.net().cells();
                    for (int i = 0; i < cells.length; i++) {
                        int then = before.net().byCell().getOrDefault(cells[i], -1);
                        if (then < 0) {
                            continue;
                        }
                        Island id = old.raw[before.offset() + then];
                        int root = part[region.offset() + i];
                        Integer first = heirs.get(id);
                        if (first == null) {
                            heirs.put(id, root);
                            raw[root] = raw[root] == null ? id : older(raw[root], id);
                        } else if (first != root) {
                            splits.add(new Split(first, root));
                        }
                    }
                }
            }
        }
    }

    private void retain(WorldPos pos, Island id, long until, Map<Island, Integer> heirs, long now) {
        Island current = locate(pos);
        if (current == null) {
            hold(pos, id, now + GRACE, heirs);
        } else {
            recent.put(pos, new Pending(current, until));
        }
    }

    private void hold(WorldPos pos, Island id, long until, Map<Island, Integer> heirs) {
        Integer heir = heirs.get(id);
        missing.put(pos, new Pending(heir == null ? id : raw[heir], until));
        expires = Math.min(expires, until);
    }

    private Island locate(WorldPos where) {
        long cell = where.cell().asLong();
        List<Region> here = regions.getOrDefault(where.realm(), List.of());
        for (Region region : here) {
            int exact = region.net().reaching(cell);
            if (exact >= 0) {
                return raw[region.offset() + exact];
            }
        }
        for (Region region : here) {
            int vertex = region.near(cell);
            if (vertex >= 0) {
                return raw[vertex];
            }
        }
        return null;
    }

    Island at(WorldPos where) {
        Pending held = missing.get(where);
        if (held != null) {
            return shown(held.island());
        }
        if (regions.isEmpty()) {
            return null;
        }
        Island id = observed.get(where);
        if (id == null) {
            id = locate(where);
            if (observed.size() < MOST_LOOKUPS) {
                observed.put(where, id == null ? UNKNOWN : id);
            }
        }
        return shown(id);
    }

    long revision() {
        return revision;
    }

    long expires() {
        return expires;
    }
}
