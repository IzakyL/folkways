package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * Who may work where, from both sides: the residents each facility takes and the facilities each resident may use.
 * Work must pass both. Either side is set on a member or on one of its groups, and the residents' side for the whole
 * colony too; the nearest level that sets it holds whole, and where none does, everything is open.
 */
public record Operators(Map<UUID, Access> facilities, Map<UUID, Access> residents,
                        ResidentGroups residentTree, FacilityGroups facilityTree) {

    public static final ResourceLocation ID =
        PlatformIds.of("folkways_core", "operators");

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();
    private static final Operators EMPTY =
        new Operators(Map.of(), Map.of(), ResidentGroups.EMPTY, FacilityGroups.EMPTY);

    private record Cached(long revision, long facilityRevision, long residentRevision, Operators operators) {
    }

    public Operators {
        facilities = Map.copyOf(facilities);
        residents = Map.copyOf(residents);
        // Without a list nothing depends on the groups, so regrouping need not replan anyone.
        if (facilities.isEmpty() && residents.isEmpty()) {
            residentTree = ResidentGroups.EMPTY;
            facilityTree = FacilityGroups.EMPTY;
        }
    }

    public record Permissions(Operators operators, UUID resident) {
        public static final Permissions OPEN = new Permissions(EMPTY, new UUID(0, 0));

        public boolean allows(UUID facility) {
            return operators.admits(facility, resident) && operators.permits(resident, facility);
        }
    }

    /** Whether the facility's own side takes the resident. */
    public boolean admits(UUID facility, UUID resident) {
        return facilities.isEmpty() || access(facility, true).value().includes(resident, residentTree);
    }

    /** Whether the resident's own side reaches the facility. */
    public boolean permits(UUID resident, UUID facility) {
        return residents.isEmpty() || access(resident, false).value().includes(facility, facilityTree);
    }

    public Permissions permissions(UUID resident) {
        return new Permissions(this, resident);
    }

    /** What this level sets itself, if anything. */
    public Optional<Access> own(UUID scope, boolean facilitySide) {
        return Optional.ofNullable((facilitySide ? facilities : residents).get(scope));
    }

    /** What holds at this level, and which level sets it: the colony where none does. */
    public Inherited<Access> access(UUID scope, boolean facilitySide) {
        return (facilitySide ? facilityTree : residentTree).nearest(scope, facilitySide ? facilities::get : residents::get)
            .orElseGet(() -> new Inherited<>(Access.OPEN, GroupTree.COLONY));
    }

    public static synchronized Operators read(Colony colony) {
        long revision = colony.keptRevision(ID);
        // Survey compares these snapshots to decide when a worker needs replanning.
        long facilityRevision = colony.keptRevision(FacilityGroups.ID);
        long residentRevision = colony.keptRevision(ResidentGroups.ID);
        Cached cached = CACHE.get(colony);
        if (cached != null && cached.revision == revision && cached.facilityRevision == facilityRevision
                && cached.residentRevision == residentRevision) {
            return cached.operators;
        }
        CompoundTag saved = colony.kept(ID);
        Operators operators = saved.isEmpty() ? EMPTY : new Operators(load(saved, "facilities"),
            load(saved, "residents"), ResidentGroups.read(colony), FacilityGroups.read(colony));
        CACHE.put(colony, new Cached(revision, facilityRevision, residentRevision, operators));
        return operators;
    }

    /** Whether a level exists to be set: a group of that side, a member of the colony, or for residents the colony. */
    public static boolean settable(Colony colony, UUID scope, boolean facilitySide) {
        return !facilitySide && scope.equals(GroupTree.COLONY) || tree(colony, facilitySide).groups().containsKey(scope)
            || assignable(colony, scope, facilitySide);
    }

    /** Whether the list may be set there; entries already on it may have gone since. */
    public static boolean accepts(Colony colony, UUID scope, boolean facilitySide, Access access) {
        Access before = read(colony).own(scope, facilitySide).orElse(Access.NONE);
        GroupTree listed = tree(colony, !facilitySide);
        return settable(colony, scope, facilitySide)
            && access.members().stream().allMatch(id -> before.members().contains(id)
                || assignable(colony, id, !facilitySide))
            && access.groups().stream().allMatch(id -> before.groups().contains(id) || listed.groups().containsKey(id));
    }

    /** Sets a level's own list; an empty one follows the level above again. */
    public static boolean set(Colony colony, UUID scope, boolean facilitySide, Optional<Access> access) {
        if (access.isPresent() ? !accepts(colony, scope, facilitySide, access.get())
                : !settable(colony, scope, facilitySide)) {
            return false;
        }
        Operators current = read(colony);
        Map<UUID, Access> next = new HashMap<>(facilitySide ? current.facilities : current.residents);
        access.ifPresentOrElse(chosen -> next.put(scope, chosen), () -> next.remove(scope));
        write(colony, facilitySide ? next : current.facilities, facilitySide ? current.residents : next);
        return true;
    }

    /** Lists one entry or takes it off. A level that followed another starts from what held there. */
    public static boolean toggle(Colony colony, UUID scope, boolean facilitySide, UUID entry, boolean group, boolean on) {
        return set(colony, scope, facilitySide,
            Optional.of(read(colony).access(scope, facilitySide).value().with(entry, group, on)));
    }

    static void removeGroup(Colony colony, UUID group) {
        remove(colony, group);
    }

    public static void removeFacility(Colony colony, UUID facility) {
        remove(colony, facility);
        FacilityGroups.removeFacility(colony, facility);
    }

    public static void removeResident(Colony colony, UUID resident) {
        remove(colony, resident);
        ResidentGroups.removeResident(colony, resident);
    }

    // Takes a deleted member or group off every list, and its own lists away.
    private static void remove(Colony colony, UUID gone) {
        Operators current = read(colony);
        write(colony, without(current.facilities, gone), without(current.residents, gone));
    }

    private static Map<UUID, Access> without(Map<UUID, Access> lists, UUID gone) {
        Map<UUID, Access> next = new HashMap<>(lists);
        next.remove(gone);
        next.replaceAll((scope, access) -> access.without(gone));
        return next;
    }

    private static GroupTree tree(Colony colony, boolean facilities) {
        return facilities ? FacilityGroups.read(colony) : ResidentGroups.read(colony);
    }

    private static boolean assignable(Colony colony, UUID member, boolean facilities) {
        return facilities ? FacilityGroups.assignable(colony, member) : ResidentGroups.assignable(colony, member);
    }

    private static void write(Colony colony, Map<UUID, Access> facilities, Map<UUID, Access> residents) {
        Operators current = read(colony);
        if (!current.facilities.equals(facilities) || !current.residents.equals(residents)) {
            colony.keep(ID, Writer.of().children("facilities", facilities.entrySet(), Operators::save)
                .children("residents", residents.entrySet(), Operators::save).tag());
        }
    }

    private static CompoundTag save(Map.Entry<UUID, Access> list) {
        Access access = list.getValue();
        return Writer.of().uuid("id", list.getKey()).flag("limited", access.limited())
            .uuids("members", access.members()).uuids("groups", access.groups()).tag();
    }

    private static Map<UUID, Access> load(CompoundTag saved, String side) {
        Map<UUID, Access> lists = new HashMap<>();
        for (Reader list : Reader.of(saved).children(side)) {
            list.uuid("id").ifPresent(id -> lists.put(id, new Access(list.flag("limited").orElse(true),
                new HashSet<>(list.uuids("members")), new HashSet<>(list.uuids("groups")))));
        }
        return lists;
    }
}
