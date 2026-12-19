package io.github.izakyl.folkways.core.plan.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Reservations indexed by both resource and owner, independent of how a game identifies stock. */
public class ClaimLedger<R, C extends ClaimLedger.Booking<R>> {

    public interface Booking<R> {
        R on();
        UUID owner();
        long amount();
    }

    private final Map<R, List<C>> byResource = new LinkedHashMap<>();
    private final Map<UUID, List<C>> byOwner = new LinkedHashMap<>();
    private long revision;
    // Told the owner of every claim taken or let go, so whoever shows the plan knows whose draws changed.
    private Consumer<UUID> moved = owner -> { };

    public void watch(Consumer<UUID> moved) {
        this.moved = moved;
    }

    public void take(C claim) {
        if (claim.amount() <= 0) {
            return;
        }
        byResource.computeIfAbsent(claim.on(), key -> new ArrayList<>()).add(claim);
        byOwner.computeIfAbsent(claim.owner(), key -> new ArrayList<>()).add(claim);
        revision++;
        moved.accept(claim.owner());
    }

    public long taken(R on) {
        long held = 0;
        for (C claim : byResource.getOrDefault(on, List.of())) {
            held += claim.amount();
        }
        return held;
    }

    public Map<R, Long> totals() {
        Map<R, Long> totals = new LinkedHashMap<>();
        byResource.forEach((resource, held) -> totals.put(resource, held.stream().mapToLong(Booking::amount).sum()));
        return totals;
    }

    public void release(UUID owner) {
        List<C> held = byOwner.remove(owner);
        if (held == null) {
            return;
        }
        revision++;
        moved.accept(owner);
        for (C claim : held) {
            List<C> onIt = byResource.get(claim.on());
            if (onIt != null && onIt.remove(claim) && onIt.isEmpty()) {
                byResource.remove(claim.on());
            }
        }
    }

    public List<C> since(UUID owner, int mark) {
        List<C> held = byOwner.getOrDefault(owner, List.of());
        return mark >= held.size() ? List.of() : List.copyOf(held.subList(mark, held.size()));
    }

    public int count(UUID owner) {
        return byOwner.getOrDefault(owner, List.of()).size();
    }

    public void drop(C claim) {
        List<C> held = byOwner.get(claim.owner());
        if (held == null || !held.remove(claim)) {
            return;
        }
        revision++;
        moved.accept(claim.owner());
        if (held.isEmpty()) {
            byOwner.remove(claim.owner());
        }
        List<C> onIt = byResource.get(claim.on());
        if (onIt != null && onIt.remove(claim) && onIt.isEmpty()) {
            byResource.remove(claim.on());
        }
    }

    // Copied on the planner thread before diagnostics read it on the server thread.
    public Map<UUID, List<C>> snapshot() {
        Map<UUID, List<C>> copy = new LinkedHashMap<>();
        byOwner.forEach((owner, claims) -> copy.put(owner, List.copyOf(claims)));
        return Map.copyOf(copy);
    }

    public long revision() {
        return revision;
    }

    public int size() {
        int held = 0;
        for (List<C> claims : byResource.values()) {
            held += claims.size();
        }
        return held;
    }
}
