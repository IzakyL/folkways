package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * Independent, colony-local whitelists. An empty list imposes no restriction.
 * Only authoritative deletions prune IDs; a list emptied by deletion becomes unrestricted.
 * Temporarily absent facilities retain assignments, and dangling IDs are harmless because absent facilities submit no work.
 */
public record Operators(Map<UUID, Set<UUID>> facilities, Map<UUID, Set<UUID>> residents) {

    private static final ResourceLocation ID =
        PlatformIds.of("folkways_core", "operators");

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();
    private static final Operators EMPTY = new Operators(Map.of(), Map.of());

    private record Cached(long revision, Operators operators) {
    }

    public Operators {
        facilities = immutable(facilities);
        residents = immutable(residents);
    }

    private static Map<UUID, Set<UUID>> immutable(Map<UUID, Set<UUID>> lists) {
        Map<UUID, Set<UUID>> copy = new HashMap<>();
        lists.forEach((id, selected) -> {
            if (!selected.isEmpty()) {
                copy.put(id, Set.copyOf(selected));
            }
        });
        return Map.copyOf(copy);
    }

    public record Permissions(Operators operators, UUID resident) {
        public static final Permissions OPEN = new Permissions(EMPTY, new UUID(0, 0));

        public boolean allows(UUID facility) {
            Set<UUID> selected = operators.residents.getOrDefault(resident, Set.of());
            Set<UUID> assigned = operators.facilities.get(facility);
            return (selected.isEmpty() || selected.contains(facility))
                && (assigned == null || assigned.contains(resident));
        }
    }

    public Permissions permissions(UUID resident) {
        return new Permissions(this, resident);
    }

    public static synchronized Operators read(Colony colony) {
        long revision = colony.keptRevision(ID);
        Cached cached = CACHE.get(colony);
        if (cached != null && cached.revision == revision) {
            return cached.operators;
        }
        CompoundTag saved = colony.kept(ID);
        Operators operators = saved.isEmpty() ? EMPTY : new Operators(read(saved.getCompound("facilities")),
            read(saved.getCompound("residents")));
        CACHE.put(colony, new Cached(revision, operators));
        return operators;
    }

    public static boolean setFacility(Colony colony, UUID facility, Set<UUID> residents) {
        Operators current = read(colony);
        Set<UUID> previous = current.facilities.getOrDefault(facility, Set.of());
        if (((!current.facilities.containsKey(facility) || !previous.containsAll(residents))
                && !assignable(colony, facility))
                || residents.stream().anyMatch(id -> !previous.contains(id) && !resident(colony, id))) {
            return false;
        }
        write(colony, new Operators(with(current.facilities, facility, residents), current.residents));
        return true;
    }

    public static boolean setResident(Colony colony, UUID resident, Set<UUID> facilities) {
        Operators current = read(colony);
        Set<UUID> previous = current.residents.getOrDefault(resident, Set.of());
        if (!resident(colony, resident)
                || facilities.stream().anyMatch(id -> !previous.contains(id) && !assignable(colony, id))) {
            return false;
        }
        write(colony, new Operators(current.facilities, with(current.residents, resident, facilities)));
        return true;
    }

    private static boolean assignable(Colony colony, UUID facility) {
        return Operations.find(colony, facility).filter(Operating::operatorAssignment).isPresent();
    }

    private static boolean resident(Colony colony, UUID id) {
        return colony.residents().stream().anyMatch(one -> one.id().equals(id));
    }

    public static boolean toggle(Colony colony, UUID facility, UUID resident, boolean facilitySide, boolean on) {
        Operators current = read(colony);
        UUID key = facilitySide ? facility : resident;
        UUID member = facilitySide ? resident : facility;
        Set<UUID> selected = new HashSet<>((facilitySide ? current.facilities : current.residents)
            .getOrDefault(key, Set.of()));
        if (on) {
            selected.add(member);
        } else {
            selected.remove(member);
        }
        return facilitySide ? setFacility(colony, facility, selected) : setResident(colony, resident, selected);
    }

    public static void removeFacility(Colony colony, UUID facility) {
        Operators current = read(colony);
        write(colony, new Operators(with(current.facilities, facility, Set.of()), without(current.residents, facility)));
    }

    public static void removeResident(Colony colony, UUID resident) {
        Operators current = read(colony);
        write(colony, new Operators(without(current.facilities, resident), with(current.residents, resident, Set.of())));
    }

    private static void write(Colony colony, Operators operators) {
        if (!read(colony).equals(operators)) {
            colony.keep(ID, operators.save());
        }
    }

    private static Map<UUID, Set<UUID>> without(Map<UUID, Set<UUID>> map, UUID member) {
        Map<UUID, Set<UUID>> next = new HashMap<>(map);
        map.forEach((key, values) -> {
            if (values.contains(member)) {
                Set<UUID> remaining = new HashSet<>(values);
                remaining.remove(member);
                next.put(key, remaining);
            }
        });
        return next;
    }

    private static Map<UUID, Set<UUID>> with(Map<UUID, Set<UUID>> map, UUID key, Set<UUID> values) {
        Map<UUID, Set<UUID>> next = new HashMap<>(map);
        if (values.isEmpty()) {
            next.remove(key);
        } else {
            next.put(key, Set.copyOf(values));
        }
        return next;
    }

    private static Map<UUID, Set<UUID>> read(CompoundTag tag) {
        Map<UUID, Set<UUID>> map = new HashMap<>();
        for (String key : tag.getAllKeys()) {
            UUID id = uuid(key);
            if (id == null) {
                continue;
            }
            Set<UUID> kept = new HashSet<>();
            for (String entry : tag.getCompound(key).getAllKeys()) {
                UUID member = uuid(entry);
                if (member != null) {
                    kept.add(member);
                }
            }
            if (!kept.isEmpty()) {
                map.put(id, Set.copyOf(kept));
            }
        }
        return Map.copyOf(map);
    }

    private static UUID uuid(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (!facilities.isEmpty()) {
            tag.put("facilities", save(facilities));
        }
        if (!residents.isEmpty()) {
            tag.put("residents", save(residents));
        }
        return tag;
    }

    private static CompoundTag save(Map<UUID, Set<UUID>> map) {
        CompoundTag tag = new CompoundTag();
        map.forEach((key, values) -> {
            CompoundTag list = new CompoundTag();
            values.forEach(value -> list.putBoolean(value.toString(), true));
            tag.put(key.toString(), list);
        });
        return tag;
    }
}
