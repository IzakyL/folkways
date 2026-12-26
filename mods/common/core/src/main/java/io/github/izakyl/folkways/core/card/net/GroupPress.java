package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.PriorityCells;
import io.github.izakyl.folkways.core.front.api.ui.PriorityTable;
import io.github.izakyl.folkways.core.front.engine.operation.Change;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.front.engine.operation.TrialEffects;
import io.github.izakyl.folkways.core.front.engine.operation.WorkLevel;
import io.github.izakyl.folkways.core.front.ui.screen.LevelTag;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/**
 * What a player does to groups, shared settings or access lists, or asks to see of them. With {@code draft} it is put
 * in the player's draft, to be saved with the rest of it, and what is told back is as the draft has it.
 */
public record GroupPress(long request, UUID colony, GroupScope scope, boolean draft, CompoundTag action)
        implements PlayPayload {
    public static final Type<GroupPress> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "group_press"));
    public static final PacketCodec<FriendlyByteBuf, GroupPress> STREAM_CODEC =
        PacketCodec.ofMember(GroupPress::encode, GroupPress::decode);
    private static final long MAX_BYTES = 256 * 1024L;

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeUUID(colony);
        buffer.writeEnum(scope);
        buffer.writeBoolean(draft);
        buffer.writeNbt(action);
    }

    private static GroupPress decode(FriendlyByteBuf buffer) {
        long request = buffer.readVarLong();
        UUID colony = buffer.readUUID();
        GroupScope scope = GroupScope.FACILITY;
        boolean draft = false;
        try {
            scope = buffer.readEnum(GroupScope.class);
            draft = buffer.readBoolean();
            CompoundTag action = NativeFields.readTag(buffer, MAX_BYTES);
            if (action != null) {
                return new GroupPress(request, colony, scope, draft, action);
            }
        } catch (RuntimeException malformed) {
            buffer.skipBytes(buffer.readableBytes());
        }
        return new GroupPress(request, colony, scope, draft, new CompoundTag());
    }

    public GroupPress(long request, UUID colony, GroupScope scope, CompoundTag action) {
        this(request, colony, scope, false, action);
    }

    private String op() {
        return action.getString("op");
    }

    private boolean facilities() {
        return scope == GroupScope.FACILITY;
    }

    /** Carries the press out on the colony at once, or puts it in the draft the player has of it. */
    boolean apply(Colony target, MinecraftServer server, Optional<SettingsDraft> draft) {
        if (scope == null || action.sizeInBytes() > MAX_BYTES) {
            return false;
        }
        try {
            Colony shown = draft.<Colony>map(SettingsDraft::trial).orElse(target);
            return switch (op()) {
                case "list", "preview" -> true;
                case "review", "save" -> draft.isPresent();
                case "discard" -> {
                    draft.ifPresent(SettingsDraft::discard);
                    yield draft.isPresent();
                }
                case "inspect" -> Operators.settable(shown, id(action, "scope"), facilities());
                // A facility's own name is set on its card, where nothing waits.
                case "label" -> facilities() && draft.isEmpty()
                    && FacilityGroups.label(target, id(action, "facility"), string("name"), icon());
                default -> {
                    List<Change> changes = changes(shown, server);
                    yield draft.map(held -> held.add(changes)).orElseGet(() -> made(changes, target));
                }
            };
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private static boolean made(List<Change> changes, Colony target) {
        return !changes.isEmpty() && changes.stream().allMatch(change -> change.run().test(target));
    }

    /** What the press changes, told so that it can be done again later; nothing when it is refused. */
    private List<Change> changes(Colony shown, MinecraftServer server) {
        return switch (op()) {
            case "create" -> create(shown);
            case "edit" -> edit(shown, server);
            case "delete" -> {
                UUID group = id(action, "group");
                yield List.of(change(shown, server, group, Component.translatable("folkways.groups.delete"), null,
                    colony -> facilities() ? FacilityGroups.delete(colony, group) : ResidentGroups.delete(colony, group)));
            }
            case "assign" -> assign(shown, server);
            // Here the scope is the side whose list is set; what is listed is of the other side.
            case "access" -> {
                UUID level = id(action, "scope");
                String mode = action.getString("mode");
                access(shown, level, mode);
                yield List.of(change(shown, server, level, SettingsDraft.field(facilities() ? "residents" : "facilities"),
                    List.of("access", scope, level, mode.equals("follow")), colony -> Operators.set(colony, level, facilities(),
                        access(colony, level, mode))));
            }
            case "list_entry" -> {
                UUID level = id(action, "scope"), entry = id(action, "entry");
                boolean whole = action.getBoolean("whole"), on = action.getBoolean("on");
                yield List.of(change(shown, server, level, SettingsDraft.field(facilities() ? "residents" : "facilities"),
                    List.of("entry", scope, level, entry),
                    colony -> Operators.toggle(colony, level, facilities(), entry, whole, on)));
            }
            case "setting" -> facilities() ? List.of() : setting(shown, server);
            case "work" -> facilities() ? List.of() : work(shown, server);
            default -> List.of();
        };
    }

    private Change change(Colony shown, MinecraftServer server, UUID level, Component what, @Nullable Object slot,
            Predicate<Colony> run) {
        return new Change(SettingsDraft.who(shown, server, level, facilities()), what, Optional.ofNullable(slot), run);
    }

    // The group gets its id here, so that whatever is done to it afterwards still finds it when it is made anew.
    private List<Change> create(Colony shown) {
        String name = string("name").orElse("");
        var icon = icon();
        var parent = optionalId("parent");
        UUID id = UUID.randomUUID();
        return List.of(new Change(Component.literal(name), Component.translatable("folkways.groups.new"), Optional.empty(),
            colony -> (facilities() ? FacilityGroups.create(colony, id, name, icon, parent)
                : ResidentGroups.create(colony, id, name, icon, parent)).isPresent()));
    }

    // Only what the press changes is done again, so that it does not undo what somebody else changes meanwhile.
    private List<Change> edit(Colony shown, MinecraftServer server) {
        UUID group = id(action, "group");
        GroupTree.Group before = tree(shown).groups().get(group);
        if (before == null) {
            return List.of();
        }
        String name = string("name").orElse("");
        var icon = icon();
        var parent = optionalId("parent");
        boolean named = !name.strip().equals(before.name());
        boolean drawn = !icon.equals(before.icon());
        boolean moved = !parent.equals(before.parent());
        String what = moved && !named && !drawn ? "folkways.groups.parent" : named ? "folkways.draft.field.name" : "folkways.draft.field.icon";
        return List.of(change(shown, server, group, Component.translatable(what),
            List.of("edit", scope, group, named, drawn, moved), colony -> {
                GroupTree.Group now = tree(colony).groups().get(group);
                if (now == null) {
                    return false;
                }
                String called = named ? name : now.name();
                var face = drawn ? icon : now.icon();
                var above = moved ? parent : now.parent();
                return facilities() ? FacilityGroups.edit(colony, group, called, face, above)
                    : ResidentGroups.edit(colony, group, called, face, above);
            }));
    }

    private GroupTree tree(Colony colony) {
        return facilities() ? FacilityGroups.read(colony) : ResidentGroups.read(colony);
    }

    // All of them or none, but each a change of its own: one that leaves later does not hold back the rest.
    private List<Change> assign(Colony shown, MinecraftServer server) {
        Set<UUID> members = members();
        Optional<UUID> group = optionalId("group");
        if (group.filter(id -> !tree(shown).groups().containsKey(id)).isPresent() || !members.stream()
                .allMatch(id -> facilities() ? FacilityGroups.assignable(shown, id) : ResidentGroups.assignable(shown, id))) {
            return List.of();
        }
        if (!draft) {
            return List.of(change(shown, server, members.iterator().next(), Component.translatable("folkways.groups.in"),
                null, colony -> assigned(colony, members, group)));
        }
        return members.stream().sorted().map(member -> change(shown, server, member,
            Component.translatable("folkways.groups.in"), List.of("assign", scope, member),
            colony -> assigned(colony, Set.of(member), group))).toList();
    }

    private boolean assigned(Colony colony, Set<UUID> members, Optional<UUID> group) {
        return facilities() ? FacilityGroups.assign(colony, members, group) : ResidentGroups.assign(colony, members, group);
    }

    // The switch leaves the list as it is; a level that followed another starts from what held there.
    private Optional<Access> access(Colony target, UUID level, String mode) {
        Access held = Operators.read(target).access(level, facilities()).value();
        return switch (mode) {
            case "follow" -> Optional.empty();
            case "open" -> Optional.of(held.limit(false));
            case "limited" -> Optional.of(held.limit(true));
            default -> throw new IllegalArgumentException("mode");
        };
    }

    // A setting sent without a value follows the level above again.
    private UnaryOperator<ResidentSettings.Level> setting() {
        boolean set = action.contains("value");
        CompoundTag value = action.getCompound("value");
        return switch (action.getString("key")) {
            case "equipment" -> {
                Optional<UUID> profile = value.hasUUID("profile") ? Optional.of(value.getUUID("profile")) : Optional.empty();
                yield own -> own.equipment(set ? Optional.of(profile) : Optional.empty());
            }
            case "hours" -> {
                Optional<WorkingHours> hours = set ? Optional.of(WorkingHours.read(value)) : Optional.empty();
                yield own -> own.hours(hours);
            }
            case "engage" -> own -> own.engage(set ? Optional.of(value.getBoolean("engage")) : Optional.empty());
            default -> throw new IllegalArgumentException("key");
        };
    }

    private List<Change> setting(Colony shown, MinecraftServer server) {
        UUID level = id(action, "scope");
        String key = action.getString("key");
        UnaryOperator<ResidentSettings.Level> setting = setting();
        CompoundTag value = action.getCompound("value");
        Optional<UUID> profile = value.hasUUID("profile") ? Optional.of(value.getUUID("profile")) : Optional.empty();
        return List.of(change(shown, server, level, Component.translatable("folkways.level." + key),
            List.of("setting", level, key), colony -> profile
                .filter(id -> EquipmentProfiles.of(colony).get(id).isEmpty()).isEmpty()
                && ResidentSettings.edit(colony, level, setting)));
    }

    // What a press makes of the rules depends on how they stand, so the rules it ends in are what is kept.
    private List<Change> work(Colony shown, MinecraftServer server) {
        UUID scope = id(action, "scope");
        WorkLevel level = WorkLevel.of(shown, server, scope).orElse(null);
        if (level == null) {
            return List.of();
        }
        List<Vocation> vocations = action.getList("vocations", Tag.TAG_STRING).stream()
            .map(each -> ResourceLocation.tryParse(each.getAsString())).filter(Objects::nonNull)
            .flatMap(id -> Vocations.of(id).stream()).toList();
        Map<Vocation, WorkRule> rules = switch (action.getString("act")) {
            case "toggle" -> PriorityTable.toggled(level, vocations);
            case "rank" -> PriorityTable.ranked(level, vocations, action.getInt("notches"));
            case "follow" -> PriorityTable.followed(level, vocations);
            default -> throw new IllegalArgumentException("act");
        };
        Component what = vocations.size() == 1 ? PriorityCells.vocationName(vocations.get(0).id())
            : Component.translatable("folkways.resident.vocations");
        return List.of(change(shown, server, scope, what, List.of("work", scope, rules.keySet()), colony -> {
            Optional<WorkLevel> at = WorkLevel.of(colony, server, scope);
            at.ifPresent(found -> rules.forEach(found::set));
            return at.isPresent();
        }));
    }

    /** What the press asked to see, once it was taken. */
    CompoundTag detail(Colony target, MinecraftServer server, Optional<SettingsDraft> draft) {
        return switch (op()) {
            case "inspect", "access", "list_entry" -> LevelTag.of(server, target, id(action, "scope"), facilities());
            case "review" -> draft.map(SettingsDraft::review).orElseGet(CompoundTag::new);
            case "save" -> draft.map(SettingsDraft::save).orElseGet(CompoundTag::new);
            case "preview" -> new GroupPress(request, colony, scope, action.getCompound("of")).effects(target, server);
            default -> new CompoundTag();
        };
    }

    // The residents a change would reach, a line for each thing it changes; none when nobody would notice.
    private CompoundTag effects(Colony target, MinecraftServer server) {
        CompoundTag tag = new CompoundTag();
        Trial trial = new Trial(target);
        try {
            if (!made(changes(trial, server), trial)) {
                return tag;
            }
        } catch (IllegalArgumentException malformed) {
            return tag;
        }
        ListTag told = new ListTag();
        TrialEffects.lines(target, server, trial).forEach(line -> {
            CompoundTag entry = new CompoundTag();
            entry.put("text", Pages.text(server.registryAccess(), line));
            told.add(entry);
        });
        tag.put("lines", told);
        return tag;
    }

    private static UUID id(CompoundTag tag, String key) {
        if (!tag.hasUUID(key)) {
            throw new IllegalArgumentException(key);
        }
        return tag.getUUID(key);
    }

    private Optional<UUID> optionalId(String key) {
        return action.contains(key) ? Optional.of(id(action, key)) : Optional.empty();
    }

    private Optional<String> string(String key) {
        if (!action.contains(key)) {
            return Optional.empty();
        }
        if (!action.contains(key, Tag.TAG_STRING)) {
            throw new IllegalArgumentException(key);
        }
        return Optional.of(action.getString(key));
    }

    private Optional<ResourceLocation> icon() {
        return string("icon").map(value -> {
            ResourceLocation icon = ResourceLocation.tryParse(value);
            if (icon == null) {
                throw new IllegalArgumentException("icon");
            }
            return icon;
        });
    }

    private Set<UUID> members() {
        ListTag list = action.getList(scope.members(), Tag.TAG_COMPOUND);
        if (list.isEmpty()) {
            throw new IllegalArgumentException(scope.members());
        }
        Set<UUID> selected = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            selected.add(id(list.getCompound(i), "id"));
        }
        return selected;
    }
}
