package io.github.izakyl.folkways.core.card.client;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A colony's groups as the server last told them, in the order they were made. */
public record GroupList(GroupScope scope, List<Group> groups) {
    public static final GroupList NONE = new GroupList(GroupScope.FACILITY, List.of());
    public static final ResourceLocation ICON = PlatformIds.vanilla("bundle");
    /** The key of the choice that puts something in no group. */
    public static final String TOP = "none";

    /** One group; {@code members} counts only direct members, {@code shut} tells that no resident may use any of them. */
    public record Group(UUID id, String name, Optional<ResourceLocation> icon, Optional<UUID> parent, int members,
                        boolean shut) {
        public ResourceLocation shownIcon() {
            return icon.orElse(ICON);
        }
    }

    public GroupList {
        groups = List.copyOf(groups);
    }

    public static GroupList parse(ListTag tag) {
        return parse(GroupScope.FACILITY, tag);
    }

    public static GroupList parse(GroupScope scope, ListTag tag) {
        List<Group> groups = new ArrayList<>();
        for (Tag each : tag) {
            CompoundTag group = (CompoundTag) each;
            groups.add(new Group(group.getUUID("id"), group.getString("name"),
                Optional.ofNullable(group.contains("icon") ? ResourceLocation.tryParse(group.getString("icon")) : null),
                group.hasUUID("parent") ? Optional.of(group.getUUID("parent")) : Optional.empty(),
                group.getInt("members"), group.getBoolean("shut")));
        }
        return new GroupList(scope, groups);
    }

    public Optional<Group> find(UUID id) {
        return groups.stream().filter(group -> group.id().equals(id)).findFirst();
    }

    /** The groups directly in this one, or at the top level for none. */
    public List<Group> under(Optional<UUID> parent) {
        return groups.stream().filter(group -> group.parent().equals(parent)).toList();
    }

    /** The group's name after those of every group around it. */
    public String path(UUID id) {
        StringBuilder path = new StringBuilder();
        Set<UUID> seen = new HashSet<>();
        for (Optional<Group> at = find(id); at.isPresent() && seen.add(at.get().id());
                at = at.get().parent().flatMap(this::find)) {
            path.insert(0, path.isEmpty() ? at.get().name() : at.get().name() + " / ");
        }
        return path.toString();
    }

    /** Whether the group is {@code around} or lies anywhere inside it. */
    public boolean within(UUID group, UUID around) {
        Set<UUID> seen = new HashSet<>();
        for (Optional<Group> at = find(group); at.isPresent() && seen.add(at.get().id());
                at = at.get().parent().flatMap(this::find)) {
            if (at.get().id().equals(around)) {
                return true;
            }
        }
        return false;
    }

    /** The groups to pick one from, by path, after a choice of none. */
    public List<Picker.Row> choices(Component none) {
        List<Picker.Row> rows = new ArrayList<>();
        rows.add(new Picker.Row(TOP, none, new ItemStack(Items.BARRIER)));
        lay(rows, Optional.empty());
        return rows;
    }

    private void lay(List<Picker.Row> rows, Optional<UUID> parent) {
        for (Group group : under(parent)) {
            rows.add(new Picker.Row(group.id().toString(), Component.literal(path(group.id())),
                stack(group.shownIcon())));
            lay(rows, Optional.of(group.id()));
        }
    }

    /** What a picked choice stands for. */
    public static Optional<UUID> picked(String key) {
        return key.equals(TOP) ? Optional.empty() : Optional.of(UUID.fromString(key));
    }

    public static ItemStack stack(ResourceLocation icon) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(icon).orElse(Items.BARRIER));
    }
}
