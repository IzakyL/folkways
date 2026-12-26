package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

public final class ResidentGroups extends GroupTree {
    public static final ResourceLocation ID = PlatformIds.of("folkways_core", "resident_groups");
    static final ResidentGroups EMPTY = new ResidentGroups(Reader.of(new CompoundTag()));
    private static final Cache<ResidentGroups> CACHE = new Cache<>();

    private ResidentGroups(Reader saved) {
        super(saved);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ResidentGroups that && groups().equals(that.groups());
    }

    @Override
    public int hashCode() {
        return groups().hashCode();
    }

    static ResidentGroups of(Map<UUID, Group> groups) {
        return new ResidentGroups(Reader.of(saveGroups(groups).tag()));
    }

    public static ResidentGroups read(Colony colony) {
        return CACHE.read(colony, ID, EMPTY, ResidentGroups::new);
    }

    public static Optional<UUID> create(Colony colony, String name, Optional<ResourceLocation> icon,
                                        Optional<UUID> parent) {
        return create(colony, UUID.randomUUID(), name, icon, parent);
    }

    /** Creates the group under an id given beforehand; empty when it is refused or the id is taken. */
    public static Optional<UUID> create(Colony colony, UUID id, String name, Optional<ResourceLocation> icon,
                                        Optional<UUID> parent) {
        return read(colony).createGroup(colony, id, name, icon, parent);
    }

    public static boolean edit(Colony colony, UUID group, String name, Optional<ResourceLocation> icon,
                               Optional<UUID> parent) {
        return read(colony).editGroup(colony, group, name, icon, parent);
    }

    public static boolean delete(Colony colony, UUID group) {
        if (!read(colony).deleteGroup(colony, group)) {
            return false;
        }
        Operators.removeGroup(colony, group);
        ResidentSettings.remove(colony, group);
        return true;
    }

    public static boolean assignable(Colony colony, UUID resident) {
        return colony.residents().stream().anyMatch(one -> one.id().equals(resident));
    }

    public static boolean assign(Colony colony, Set<UUID> residents, Optional<UUID> group) {
        return residents.stream().allMatch(id -> assignable(colony, id))
            && read(colony).assignMembers(colony, residents, group);
    }

    static void removeResident(Colony colony, UUID resident) {
        ResidentGroups current = read(colony);
        if (current.groupId(resident) != null) {
            current.assignMembers(colony, Set.of(resident), Optional.empty());
        }
        ResidentSettings.remove(colony, resident);
    }

    @Override
    void save(Colony colony, Map<UUID, Group> next) {
        ResidentSettings.changing(colony, () -> colony.keep(ID, saveGroups(next).tag()));
    }
}
