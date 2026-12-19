package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Hold;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class KitchenBookings {

    private record Station(long generation, boolean allowed) {
    }

    private final Map<WorldPos, LinkedHashMap<UUID, Long>> turns = new LinkedHashMap<>();
    private final Map<WorldPos, Station> stations = new LinkedHashMap<>();
    private final Map<WorldPos, UUID> facilities = new LinkedHashMap<>();
    private final Map<WorldPos, Set<Runnable>> withdrawn = new LinkedHashMap<>();
    private long epoch;
    private long revision;

    public synchronized void admit(WorldPos at) {
        Station before = stations.get(at);
        if (before == null) {
            stations.put(at, new Station(epoch, true));
        } else if (!before.allowed()) {
            stations.put(at, new Station(++revision, true));
        }
    }

    public synchronized void admit(WorldPos at, UUID facility) {
        admit(at);
        facilities.put(at, facility);
    }

    // Bind the facility once when recovery is created, before its planned hook caches the goal.
    public synchronized Grown recovery(WorldPos at, Node node) {
        Grown goal = Grown.of(node);
        UUID facility = facilities.get(at);
        return facility == null ? goal : goal.atFacility(facility);
    }

    public void withdraw(WorldPos at) {
        Set<Runnable> listeners;
        synchronized (this) {
            stations.put(at, new Station(++revision, false));
            turns.remove(at);
            facilities.remove(at);
            listeners = withdrawn.remove(at);
        }
        if (listeners != null) {
            listeners.forEach(Runnable::run);
        }
    }

    // Station changes can invalidate turns that are waiting for inputs or have no worker yet.
    public synchronized Runnable whenWithdrawn(WorldPos at, Runnable listener) {
        withdrawn.computeIfAbsent(at, ignored -> new LinkedHashSet<>()).add(listener);
        return () -> unlisten(at, listener);
    }

    private synchronized void unlisten(WorldPos at, Runnable listener) {
        withdrawn.computeIfPresent(at, (cell, listeners) -> {
            listeners.remove(listener);
            return listeners.isEmpty() ? null : listeners;
        });
    }

    public synchronized boolean free(WorldPos at) {
        return station(at).allowed() && !turns.containsKey(at);
    }

    public synchronized boolean valid(WorldPos at, UUID turn) {
        Map<UUID, Long> queue = turns.get(at);
        return station(at).allowed() && queue != null && queue.containsKey(turn);
    }

    public synchronized boolean cancelled(WorldPos at, UUID turn) {
        return !valid(at, turn);
    }

    public synchronized long generation(WorldPos at) {
        return station(at).generation();
    }

    public synchronized boolean valid(WorldPos at, UUID turn, long generation) {
        return generation == station(at).generation() && valid(at, turn);
    }

    public synchronized boolean cancelled(WorldPos at, UUID turn, long generation) {
        return !valid(at, turn, generation);
    }
    public synchronized boolean first(WorldPos at, UUID lastNode) {
        Map<UUID, Long> queue = turns.get(at);
        return station(at).allowed() && queue != null && !queue.isEmpty()
            && queue.keySet().iterator().next().equals(lastNode);
    }

    public synchronized Hold hold(WorldPos at, UUID lastNode) {
        return hold(at, lastNode, 0);
    }

    public synchronized Hold hold(WorldPos at, UUID lastNode, long estimatedTicks) {
        long duration = Math.max(0, estimatedTicks);
        long generation = station(at).generation();
        long created = epoch;
        return new Hold() {
            private boolean held;
            private Set<UUID> after = Set.of();

            private boolean current() {
                Station now = station(at);
                return created == epoch && generation == now.generation() && now.allowed();
            }

            @Override
            public Optional<RefusalKind> take() {
                synchronized (KitchenBookings.this) {
                    if (!current()) {
                        return Optional.of(CookeryRefusal.STATION_CHANGED);
                    }
                    if (held) {
                        return Optional.empty();
                    }
                    LinkedHashMap<UUID, Long> queue = turns.computeIfAbsent(at, ignored -> new LinkedHashMap<>());
                    if (queue.containsKey(lastNode)) {
                        return Optional.of(CookeryRefusal.STATION_BUSY);
                    }
                    after = Set.copyOf(queue.keySet());
                    queue.put(lastNode, duration);
                    held = true;
                    return Optional.empty();
                }
            }

            @Override
            public long estimatedWaitTicks() {
                synchronized (KitchenBookings.this) {
                    if (!current()) { return 0; }
                    var queue = turns.get(at);
                    if (queue == null) { return 0; }
                    long ticks = 0;
                    for (var entry : queue.entrySet()) {
                        if (entry.getKey().equals(lastNode)) { break; }
                        ticks = entry.getValue() > Long.MAX_VALUE - ticks ? Long.MAX_VALUE : ticks + entry.getValue();
                    }
                    return ticks;
                }
            }

            @Override
            public Set<UUID> after() {
                return after;
            }

            @Override
            public void release(Ending how) {
                synchronized (KitchenBookings.this) {
                    if (!held) {
                        return;
                    }
                    held = false;
                    after = Set.of();
                    // A stable recovery id may be booked again after re-marking; its old hold must not release it.
                    if (!current()) {
                        return;
                    }
                    LinkedHashMap<UUID, Long> queue = turns.get(at);
                    if (queue != null) {
                        queue.remove(lastNode);
                        if (queue.isEmpty()) {
                            turns.remove(at);
                        }
                    }
                }
            }
        };
    }

    private Station station(WorldPos at) {
        return stations.getOrDefault(at, new Station(epoch, true));
    }

    public void clear() {
        List<Runnable> listeners;
        synchronized (this) {
            epoch = ++revision;
            turns.clear();
            stations.clear();
            facilities.clear();
            listeners = withdrawn.values().stream().flatMap(Set::stream).toList();
            withdrawn.clear();
        }
        listeners.forEach(Runnable::run);
    }
}
