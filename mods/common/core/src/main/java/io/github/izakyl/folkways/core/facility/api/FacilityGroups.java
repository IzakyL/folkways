package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

public final class FacilityGroups extends GroupTree {
    public static final ResourceLocation ID = PlatformIds.of("folkways_core", "facility_groups");
    static final FacilityGroups EMPTY = new FacilityGroups(Reader.of(new CompoundTag()));
    private static final Cache<FacilityGroups> CACHE = new Cache<>();

    public record Label(Optional<String> name, Optional<ResourceLocation> icon) {
    }

    private final Map<UUID, Label> labels;

    private FacilityGroups(Reader saved) {
        super(saved);
        Map<UUID, Label> labels = new HashMap<>();
        for (Reader label : saved.children("labels")) {
            label.uuid("id").ifPresent(id -> labels.put(id, new Label(label.string("name"), label.id("icon"))));
        }
        this.labels = Map.copyOf(labels);
    }

    public Map<UUID, Label> labels() {
        return labels;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FacilityGroups that && groups().equals(that.groups()) && labels.equals(that.labels);
    }

    @Override
    public int hashCode() {
        return 31 * groups().hashCode() + labels.hashCode();
    }

    static FacilityGroups of(Map<UUID, Group> groups) {
        return new FacilityGroups(Reader.of(saveGroups(groups).tag()));
    }

    public static FacilityGroups read(Colony colony) {
        return CACHE.read(colony, ID, EMPTY, FacilityGroups::new);
    }

    public static boolean labelable(Colony colony, UUID facility, Optional<String> name,
                                    Optional<ResourceLocation> icon) {
        return name.filter(raw -> !validName(raw)).isEmpty() && validIcon(icon) && assignable(colony, facility);
    }

    public static boolean label(Colony colony, UUID facility, Optional<String> name, Optional<ResourceLocation> icon) {
        if (!labelable(colony, facility, name, icon)) {
            return false;
        }
        name = name.map(String::strip).filter(value -> !value.isEmpty());
        FacilityGroups current = read(colony);
        Map<UUID, Label> labels = new HashMap<>(current.labels);
        if (name.isEmpty() && icon.isEmpty()) {
            labels.remove(facility);
        } else {
            labels.put(facility, new Label(name, icon));
        }
        if (!labels.equals(current.labels)) {
            save(colony, current.groups(), labels);
        }
        return true;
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
        return true;
    }

    public static boolean assignable(Colony colony, UUID facility) {
        return Operations.find(colony, facility).filter(Operating::operatorAssignment).isPresent();
    }

    public static boolean assign(Colony colony, Set<UUID> facilities, Optional<UUID> group) {
        return facilities.stream().allMatch(id -> assignable(colony, id))
            && read(colony).assignMembers(colony, facilities, group);
    }

    public static void removeFacility(Colony colony, UUID facility) {
        FacilityGroups current = read(colony);
        if (current.groupId(facility) == null && !current.labels.containsKey(facility)) {
            return;
        }
        Map<UUID, Label> labels = new HashMap<>(current.labels);
        labels.remove(facility);
        save(colony, current.move(Set.of(facility), Optional.empty()), labels);
    }

    @Override
    void save(Colony colony, Map<UUID, Group> next) {
        save(colony, next, labels);
    }

    private static void save(Colony colony, Map<UUID, Group> groups, Map<UUID, Label> labels) {
        Writer out = saveGroups(groups);
        if (!labels.isEmpty()) {
            out.children("labels", labels.entrySet(), entry -> {
                Label label = entry.getValue();
                Writer saved = Writer.of().uuid("id", entry.getKey()).id("icon", label.icon);
                label.name.ifPresent(name -> saved.string("name", name));
                return saved.tag();
            });
        }
        colony.keep(ID, out.tag());
    }
}
