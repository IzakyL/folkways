package io.github.izakyl.folkways.core.facility.api;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Who a facility takes, or what a resident may use: everything, or, while {@code limited}, exactly the members and whole
 * groups listed. A limited list with nothing on it lets nothing in, so removing or deleting its last entry never lifts
 * the limit. The list is kept while the limit is off, and may be filled before it is turned on.
 */
public record Access(boolean limited, Set<UUID> members, Set<UUID> groups) {
    public static final Access OPEN = new Access(false, Set.of(), Set.of());
    public static final Access NONE = only(Set.of(), Set.of());

    public Access {
        members = Set.copyOf(members);
        groups = Set.copyOf(groups);
    }

    public static Access only(Set<UUID> members, Set<UUID> groups) {
        return new Access(true, members, groups);
    }

    /** A listed group takes in the groups inside it. */
    public boolean includes(UUID member, GroupTree tree) {
        return !limited || members.contains(member) || !groups.isEmpty() && tree.inside(member, groups);
    }

    public Access limit(boolean on) {
        return new Access(on, members, groups);
    }

    /** Whether the limit is on with nothing listed, so that nothing at all is let in. */
    public boolean shut() {
        return limited && members.isEmpty() && groups.isEmpty();
    }

    /** Lists an entry or takes it off; only {@link #limit} decides whether the list holds. */
    public Access with(UUID entry, boolean group, boolean on) {
        Set<UUID> next = new HashSet<>(group ? groups : members);
        if (on) {
            next.add(entry);
        } else {
            next.remove(entry);
        }
        return group ? new Access(limited, members, next) : new Access(limited, next, groups);
    }

    Access without(UUID entry) {
        return members.contains(entry) ? with(entry, false, false)
            : groups.contains(entry) ? with(entry, true, false) : this;
    }
}
