package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** Immutable, ordered colony groups with an index of direct members. */
public abstract sealed class GroupTree permits FacilityGroups, ResidentGroups {
    public static final int MAX_NAME = 32;
    public static final int MAX_GROUPS = 256;
    public static final int MAX_DEPTH = 8;
    /** The level above every group, whose settings hold for the whole colony. */
    public static final UUID COLONY = new UUID(0, 0);

    public record Group(UUID id, String name, Optional<ResourceLocation> icon, Optional<UUID> parent, Set<UUID> members) {
        public Group {
            members = Set.copyOf(members);
        }

        private Group withMembers(Set<UUID> next) {
            return new Group(id, name, icon, parent, next);
        }
    }

    private final Map<UUID, Group> groups;
    private final Map<UUID, UUID> membership = new HashMap<>();

    GroupTree(Reader saved) {
        Map<UUID, Group> ordered = new LinkedHashMap<>();
        for (Reader group : saved.children("groups")) {
            group.uuid("id").ifPresent(id -> ordered.put(id, new Group(id, group.string("name").orElse(""),
                group.id("icon"), group.uuid("parent"), Set.copyOf(group.uuids("members")))));
        }
        groups = Collections.unmodifiableMap(ordered);
        groups.forEach((id, group) -> group.members.forEach(member -> membership.put(member, id)));
    }

    public Map<UUID, Group> groups() {
        return groups;
    }

    UUID groupId(UUID member) {
        return membership.get(member);
    }

    public Optional<Group> groupOf(UUID member) {
        return Optional.ofNullable(groups.get(groupId(member)));
    }

    /** Whether a member, or a group, lies in one of these groups or in a group inside it. */
    public boolean inside(UUID scope, Set<UUID> wanted) {
        for (Group group = around(scope); group != null; group = group.parent.map(groups::get).orElse(null)) {
            if (wanted.contains(group.id)) {
                return true;
            }
        }
        return false;
    }

    /** The nearest level with a setting: the scope itself, then its groups from the inside out, then the colony. */
    public <T> Optional<Inherited<T>> nearest(UUID scope, Function<UUID, T> setting) {
        T own = setting.apply(scope);
        if (own != null) {
            return Optional.of(new Inherited<>(own, scope));
        }
        for (Group group = around(scope); group != null; group = group.parent.map(groups::get).orElse(null)) {
            T set = setting.apply(group.id);
            if (set != null) {
                return Optional.of(new Inherited<>(set, group.id));
            }
        }
        return Optional.ofNullable(setting.apply(COLONY)).map(set -> new Inherited<>(set, COLONY));
    }

    /** The level a scope follows where it sets nothing itself. */
    public UUID above(UUID scope) {
        Group group = groups.get(scope);
        return group == null ? Optional.ofNullable(groupId(scope)).orElse(COLONY) : group.parent.orElse(COLONY);
    }

    private Group around(UUID scope) {
        Group group = groups.get(scope);
        return group == null ? groups.get(groupId(scope)) : group;
    }

    public String path(UUID group) {
        ArrayDeque<String> names = new ArrayDeque<>();
        Group current = groups.get(group);
        while (current != null && names.size() < MAX_DEPTH) {
            names.addFirst(current.name);
            current = current.parent.map(groups::get).orElse(null);
        }
        return String.join(" / ", names);
    }

    static final class Cache<T extends GroupTree> {
        private record Cached<T>(long revision, T snapshot) {
        }

        private final Map<Colony, Cached<T>> snapshots = new WeakHashMap<>();

        synchronized T read(Colony colony, ResourceLocation id, T empty, Function<Reader, T> load) {
            long revision = colony.keptRevision(id);
            Cached<T> cached = snapshots.get(colony);
            if (cached != null && cached.revision == revision) {
                return cached.snapshot;
            }
            CompoundTag saved = colony.kept(id);
            T snapshot = saved.isEmpty() ? empty : load.apply(Reader.of(saved));
            snapshots.put(colony, new Cached<>(revision, snapshot));
            return snapshot;
        }
    }

    Optional<UUID> createGroup(Colony colony, UUID id, String name, Optional<ResourceLocation> icon,
                               Optional<UUID> parent) {
        if (groups.size() >= MAX_GROUPS || groups.containsKey(id)) {
            return Optional.empty();
        }
        return put(colony, new Group(id, name, icon, parent, Set.of())) ? Optional.of(id) : Optional.empty();
    }

    boolean editGroup(Colony colony, UUID group, String name, Optional<ResourceLocation> icon,
                      Optional<UUID> parent) {
        Group previous = groups.get(group);
        return previous != null && put(colony, new Group(group, name, icon, parent, previous.members));
    }

    /** Whether a group could be created, or an existing one changed, to this. */
    public boolean accepts(Optional<UUID> group, String name, Optional<ResourceLocation> icon, Optional<UUID> parent) {
        if (group.isPresent() ? !groups.containsKey(group.get()) : groups.size() >= MAX_GROUPS) {
            return false;
        }
        return with(new Group(group.orElseGet(UUID::randomUUID), name, icon, parent, Set.of())).isPresent();
    }

    private boolean put(Colony colony, Group group) {
        var next = with(group);
        next.ifPresent(changed -> write(colony, changed));
        return next.isPresent();
    }

    Optional<Map<UUID, Group>> with(Group group) {
        if (group.name.isBlank() || !validName(group.name) || !validIcon(group.icon)) {
            return Optional.empty();
        }
        Map<UUID, Group> next = new LinkedHashMap<>(groups);
        next.put(group.id, new Group(group.id, group.name.strip(), group.icon, group.parent, group.members));
        // Check every path after reparenting. The depth bound also rejects cycles.
        for (Group child : next.values()) {
            int depth = 1;
            while (child.parent.isPresent()) {
                child = next.get(child.parent.get());
                if (child == null || ++depth > MAX_DEPTH) {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(next);
    }

    static boolean validName(String raw) {
        String name = raw.strip();
        return name.codePointCount(0, name.length()) <= MAX_NAME
            && raw.codePoints().noneMatch(c -> Character.isISOControl(c) || c == '§');
    }

    static boolean validIcon(Optional<ResourceLocation> icon) {
        return icon.isEmpty() || (BuiltInRegistries.ITEM.containsKey(icon.get())
            && !icon.get().equals(BuiltInRegistries.ITEM.getDefaultKey()));
    }

    boolean deleteGroup(Colony colony, UUID group) {
        var next = without(group);
        next.ifPresent(left -> write(colony, left));
        return next.isPresent();
    }

    Optional<Map<UUID, Group>> without(UUID group) {
        Map<UUID, Group> next = new LinkedHashMap<>(groups);
        Group removed = next.remove(group);
        if (removed == null) {
            return Optional.empty();
        }
        next.replaceAll((id, child) -> child.parent.filter(group::equals).isPresent()
            ? new Group(id, child.name, child.icon, removed.parent, child.members) : child);
        removed.parent.ifPresent(id -> {
            Group parent = next.get(id);
            Set<UUID> members = new HashSet<>(parent.members);
            members.addAll(removed.members);
            next.put(id, parent.withMembers(members));
        });
        return Optional.of(next);
    }

    boolean assignMembers(Colony colony, Set<UUID> members, Optional<UUID> target) {
        if (target.isPresent() && !groups.containsKey(target.get())) {
            return false;
        }
        write(colony, move(members, target));
        return true;
    }

    Map<UUID, Group> move(Set<UUID> selected, Optional<UUID> target) {
        Map<UUID, Group> next = new LinkedHashMap<>(groups);
        Set<UUID> affected = new HashSet<>();
        for (UUID member : selected) {
            UUID previous = groupId(member);
            if (previous != null) {
                affected.add(previous);
            }
        }
        target.ifPresent(affected::add);
        for (UUID id : affected) {
            Group group = groups.get(id);
            Set<UUID> members = new HashSet<>(group.members);
            if (id.equals(target.orElse(null))) {
                members.addAll(selected);
            } else {
                members.removeAll(selected);
            }
            next.put(id, group.withMembers(members));
        }
        return next;
    }

    private void write(Colony colony, Map<UUID, Group> next) {
        if (!groups.equals(next)) {
            save(colony, next);
        }
    }

    abstract void save(Colony colony, Map<UUID, Group> next);

    static Writer saveGroups(Map<UUID, Group> groups) {
        Writer out = Writer.of();
        if (!groups.isEmpty()) {
            out.children("groups", groups.values(), group -> Writer.of().uuid("id", group.id)
                .string("name", group.name).id("icon", group.icon).uuid("parent", group.parent)
                .uuids("members", group.members).tag());
        }
        return out;
    }
}
