package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.front.engine.operation.TrialEffects;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** Facility labels and groups of either kind, as state paths. What a group sets is in {@link LevelStatePaths}. */
final class AccessStatePaths {

    private static final String PREVIEW = "folkways.assistant.preview.";

    private AccessStatePaths() {
    }

    static void register(StateRegistry registry) {
        var operations = registry.operations();
        var group = ActionTools.fields("id:string", "side:string", "name:string", "icon:string", "parent:string",
            "members:array");
        strings(group, "members");
        operations.registerInternal(new OperationRegistry.Spec(QueryRegistry.spec("set_group",
            "Create or change a group of facilities or residents.", group, "id", "side"),
            "settings", false, true), AccessStatePaths::group);
        operations.registerInternal(new OperationRegistry.Spec(QueryRegistry.spec("delete_group",
            "Delete a group of facilities or residents.", ActionTools.fields("id:string", "side:string"),
            "id", "side"), "settings", true), AccessStatePaths::deleteGroup);
        operations.registerInternal(new OperationRegistry.Spec(QueryRegistry.spec("set_facility_label",
            "Set a facility's shown name and icon.", ActionTools.fields("id:string", "name:string", "icon:string"),
            "id"), "settings", false, true), AccessStatePaths::label);

        registry.registerRead("residents/*/group", keys -> uuid(keys.getFirst()));
        for (String side : List.of("facility", "resident")) {
            registry.register(side + "_groups/*", keys -> { }, (keys, value) -> {
                JsonObject args = given(value, Set.of("name", "icon", "parent", "members"));
                args.addProperty("id", keys.getFirst());
                args.addProperty("side", side);
                return new StateRegistry.Operation("set_group", args);
            }, (keys, value) -> {
                JsonObject args = StateTools.arguments("id", keys.getFirst());
                args.addProperty("side", side);
                return new StateRegistry.Operation("delete_group", args);
            }, AccessStatePaths::merge, StateRegistry.Footprint.GLOBAL);
        }
        registry.register("facilities/*/label", keys -> { }, (keys, value) -> {
            JsonObject args = given(value, Set.of("name", "icon"));
            args.addProperty("id", keys.getFirst());
            return new StateRegistry.Operation("set_facility_label", args);
        }, (keys, value) -> new StateRegistry.Operation("set_facility_label",
            StateTools.arguments("id", keys.getFirst())), StateRegistry.Footprint.GLOBAL);
    }

    static void strings(JsonObject fields, String array) {
        fields.getAsJsonObject(array).add("items", ActionTools.fields("id:string").get("id"));
    }

    // None and a missing field both mean the default.
    private static JsonObject given(JsonElement value, Set<String> fields) {
        JsonObject args = StateTools.object(value).deepCopy();
        if (!fields.containsAll(args.keySet())) {
            throw invalid();
        }
        args.entrySet().removeIf(entry -> entry.getValue().isJsonNull());
        return args;
    }

    private static JsonElement merge(JsonElement before, JsonElement after) {
        if (!before.isJsonObject()) {
            return after;
        }
        JsonObject merged = before.getAsJsonObject().deepCopy();
        after.getAsJsonObject().entrySet().forEach(entry -> merged.add(entry.getKey(), entry.getValue()));
        return merged;
    }

    // --- reads

    static void capture(StateContext context, Map<String, JsonElement> values) {
        LevelStatePaths.capture(context, values);
        context.colony().residents().forEach(resident ->
            values.put("residents/" + resident.id() + "/group", residentGroup(context, resident.id())));
        for (boolean facility : new boolean[] {true, false}) {
            String root = facility ? "facility_groups/" : "resident_groups/";
            tree(context.colony(), facility).groups().values().forEach(group ->
                values.put(root + group.id(), groupValue(group)));
        }
    }

    static void captureFacility(StateContext context, Operating operating, String path,
            Map<String, JsonElement> values) {
        var colony = context.colony();
        LevelStatePaths.facilitySide(colony, operating.id(), path, values);
        var label = FacilityGroups.read(colony).labels().get(operating.id());
        if (label != null) {
            JsonObject shown = new JsonObject();
            label.name().ifPresent(name -> shown.addProperty("name", name));
            label.icon().ifPresent(icon -> shown.addProperty("icon", icon.toString()));
            values.put(path + "/label", shown);
        }
    }

    static JsonElement residentGroup(StateContext context, UUID resident) {
        var groups = ResidentGroups.read(context.colony());
        return groups.groupOf(resident).<JsonElement>map(group -> {
            JsonObject told = StateTools.arguments("id", group.id().toString());
            told.addProperty("path", groups.path(group.id()));
            return told;
        }).orElse(JsonNull.INSTANCE);
    }

    /** Adds what the resident sets itself, with what holds for it. */
    static void addAssignments(StateContext context, UUID resident, JsonObject data) {
        LevelStatePaths.residentSide(context.colony(), resident).forEach(data::add);
    }

    private static JsonObject groupValue(GroupTree.Group group) {
        JsonObject value = new JsonObject();
        value.addProperty("name", group.name());
        value.add("icon", group.icon().<JsonElement>map(icon -> new JsonPrimitive(icon.toString()))
            .orElse(JsonNull.INSTANCE));
        value.add("parent", group.parent().<JsonElement>map(parent -> new JsonPrimitive(parent.toString()))
            .orElse(JsonNull.INSTANCE));
        value.add("members", ids(group.members()));
        return value;
    }

    static JsonArray ids(Set<UUID> ids) {
        JsonArray values = new JsonArray();
        ids.stream().sorted().forEach(id -> values.add(id.toString()));
        return values;
    }

    // --- writes

    private static OperationRegistry.Plan group(StateContext context, JsonObject args) {
        var colony = context.colony();
        boolean facility = facilitySide(args);
        var tree = tree(colony, facility);
        String key = args.get("id").getAsString();
        Optional<UUID> existing = tree.groups().keySet().stream().filter(id -> id.toString().equals(key)).findFirst();
        var before = existing.map(tree.groups()::get);
        String name = args.has("name") ? args.get("name").getAsString() : before.map(GroupTree.Group::name).orElse(key);
        Optional<ResourceLocation> icon = icon(args);
        Optional<UUID> parent = args.has("parent") ? Optional.of(uuid(args.get("parent").getAsString()))
            : Optional.empty();
        Set<UUID> old = before.map(GroupTree.Group::members).orElse(Set.of());
        Set<UUID> members = args.has("members") ? uuids(args, "members") : old;
        Set<UUID> added = without(members, old);
        Set<UUID> removed = without(old, members);
        if (!tree.accepts(existing, name, icon, parent) || !added.stream().allMatch(id -> facility
                ? FacilityGroups.assignable(colony, id) : ResidentGroups.assignable(colony, id))) {
            throw invalid();
        }
        MutableComponent summary = titled(existing.isPresent() ? groupTitle(tree, facility, existing.get())
            : Component.translatable(PREVIEW + (facility ? "new_facility_group" : "new_resident_group"), name));
        Component none = Component.translatable(PREVIEW + "none");
        before.filter(group -> !group.name().equals(name.strip())).ifPresent(group ->
            changed(summary, PREVIEW + "name", Component.literal(group.name()), Component.literal(name.strip())));
        changed(summary, PREVIEW + "icon", before.flatMap(GroupTree.Group::icon).map(AccessStatePaths::itemName)
            .orElse(none), icon.map(AccessStatePaths::itemName).orElse(none));
        changed(summary, "folkways.groups.parent", before.flatMap(GroupTree.Group::parent)
            .<Component>map(id -> Component.literal(tree.path(id))).orElse(none),
            parent.<Component>map(id -> Component.literal(tree.path(id))).orElse(none));
        Function<UUID, Component> member = facility ? id -> facilityName(colony, id) : id -> residentName(context, id);
        if (!added.isEmpty()) {
            summary.append("\n").append(Component.translatable(PREVIEW + "members_added", names(added, member)));
        }
        if (!removed.isEmpty()) {
            summary.append("\n").append(Component.translatable(PREVIEW + "members_removed", names(removed, member)));
        }
        Predicate<Colony> change = target -> {
            Optional<UUID> id = existing;
            if (id.isEmpty()) {
                id = facility ? FacilityGroups.create(target, name, icon, parent)
                    : ResidentGroups.create(target, name, icon, parent);
            } else if (!(facility ? FacilityGroups.edit(target, id.get(), name, icon, parent)
                    : ResidentGroups.edit(target, id.get(), name, icon, parent))) {
                return false;
            }
            // A member already gone needs no leaving, and would refuse the rest.
            Set<UUID> leaving = new HashSet<>(removed);
            leaving.removeIf(one -> !(facility ? FacilityGroups.assignable(target, one)
                : ResidentGroups.assignable(target, one)));
            return id.isPresent() && assign(target, facility, added, id)
                && assign(target, facility, leaving, Optional.empty());
        };
        effects(context, summary, change);
        return plan(summary, args, before.map(group -> groupValue(group).toString()).orElse("null"),
            () -> change.test(colony));
    }

    private static OperationRegistry.Plan deleteGroup(StateContext context, JsonObject args) {
        var colony = context.colony();
        boolean facility = facilitySide(args);
        UUID id = uuid(args.get("id").getAsString());
        var tree = tree(colony, facility);
        var group = tree.groups().get(id);
        if (group == null) {
            throw invalid();
        }
        MutableComponent summary = titled(groupTitle(tree, facility, id)).append("\n")
            .append(Component.translatable("folkways.groups.delete")).append("\n")
            .append(Component.translatable("folkways.groups.delete.tip"));
        // Residents list groups of facilities, and the other way round. Deleting the last entry leaves nothing allowed.
        var operators = Operators.read(colony);
        Access last = Access.only(Set.of(), Set.of(id));
        Set<UUID> emptied = new HashSet<>();
        (facility ? operators.residents() : operators.facilities()).forEach((owner, access) -> {
            if (access.equals(last)) {
                emptied.add(owner);
            }
        });
        boolean sets = operators.own(id, facility).isPresent()
            || !facility && !ResidentSettings.read(colony).own(id).equals(ResidentSettings.Level.FOLLOW);
        if (sets) {
            summary.append("\n").append(Component.translatable(PREVIEW + "group_settings_lost"));
        }
        if (!emptied.isEmpty()) {
            summary.append("\n").append(Component.translatable(PREVIEW + (facility ? "emptied_residents"
                : "emptied_facilities"), names(emptied, owner -> LevelStatePaths.title(context, owner, !facility))));
        }
        Predicate<Colony> delete = target -> facility ? FacilityGroups.delete(target, id)
            : ResidentGroups.delete(target, id);
        effects(context, summary, delete);
        return plan(summary, args, groupValue(group) + ids(emptied).toString() + sets,
            () -> delete.test(colony));
    }

    private static OperationRegistry.Plan label(StateContext context, JsonObject args) {
        var colony = context.colony();
        UUID id = facility(context, args);
        var operating = Operations.find(colony, id).orElseThrow(AccessStatePaths::invalid);
        Optional<String> name = args.has("name") ? Optional.of(args.get("name").getAsString().strip())
            .filter(text -> !text.isEmpty()) : Optional.empty();
        Optional<ResourceLocation> icon = icon(args);
        if (!FacilityGroups.labelable(colony, id, name, icon)) {
            throw invalid();
        }
        var before = Optional.ofNullable(FacilityGroups.read(colony).labels().get(id));
        MutableComponent summary = titled(operating.shownTitle(colony));
        changed(summary, PREVIEW + "name", operating.shownTitle(colony),
            name.<Component>map(Component::literal).orElseGet(operating::title));
        Component standard = Component.translatable(PREVIEW + "default_icon");
        changed(summary, PREVIEW + "icon", before.flatMap(FacilityGroups.Label::icon)
            .map(AccessStatePaths::itemName).orElse(standard), icon.map(AccessStatePaths::itemName).orElse(standard));
        return plan(summary, args, before.toString(), () -> FacilityGroups.label(colony, id, name, icon));
    }

    private static boolean assign(Colony colony, boolean facility, Set<UUID> members, Optional<UUID> group) {
        return members.isEmpty() || (facility ? FacilityGroups.assign(colony, members, group)
            : ResidentGroups.assign(colony, members, group));
    }

    static OperationRegistry.Plan plan(Component summary, JsonObject args, String state,
            BooleanSupplier apply) {
        return new OperationRegistry.Plan(summary, args, state, () -> CompletableFuture.completedFuture(
            apply.getAsBoolean() ? new ToolReply(args, List.of()) : ToolReply.error("invalid_arguments")));
    }

    // --- words

    // The first part names what the change is about, for ActionSummaries.subject.
    static MutableComponent titled(Component title) {
        return Component.empty().append(title);
    }

    static void effects(StateContext context, MutableComponent summary, Predicate<Colony> change) {
        Trial trial = new Trial(context.colony());
        change.test(trial);
        TrialEffects.lines(context.colony(), context.server(), trial)
            .forEach(line -> summary.append("\n").append(line));
    }

    static void changed(MutableComponent summary, String what, Component before, Component after) {
        if (!before.equals(after)) {
            summary.append("\n").append(Component.translatable(PREVIEW + "changed", Component.translatable(what),
                before, after));
        }
    }

    private static Component names(Set<UUID> ids, Function<UUID, Component> name) {
        if (ids.isEmpty()) {
            return Component.translatable(PREVIEW + "none");
        }
        MutableComponent names = Component.empty();
        ids.stream().sorted().forEach(id -> {
            if (!names.getSiblings().isEmpty()) {
                names.append(", ");
            }
            names.append(name.apply(id));
        });
        return names;
    }

    static Component groupTitle(GroupTree tree, boolean facility, UUID id) {
        return Component.translatable(PREVIEW + (facility ? "facility_group" : "resident_group"), tree.path(id));
    }

    private static Component itemName(ResourceLocation id) {
        return BuiltInRegistries.ITEM.get(id).getDescription();
    }

    private static Component residentName(StateContext context, UUID id) {
        return Residents.of(context.colony(), context.server(), id).map(body -> body.mob().getName())
            .orElseGet(() -> Component.literal(id.toString()));
    }

    private static Component facilityName(Colony colony, UUID id) {
        return Operations.find(colony, id).map(operating -> operating.shownTitle(colony))
            .orElseGet(() -> Component.literal(id.toString()));
    }

    static Component memberName(StateContext context, UUID id, boolean facility) {
        return facility ? facilityName(context.colony(), id) : residentName(context, id);
    }

    // --- arguments

    static GroupTree tree(Colony colony, boolean facility) {
        return facility ? FacilityGroups.read(colony) : ResidentGroups.read(colony);
    }

    private static boolean facilitySide(JsonObject args) {
        return args.get("side").getAsString().equals("facility");
    }

    private static UUID facility(StateContext context, JsonObject args) {
        return FacilityTools.find(context, args.get("id").getAsString()).orElseThrow(AccessStatePaths::invalid).id();
    }

    private static Optional<ResourceLocation> icon(JsonObject args) {
        if (!args.has("icon")) {
            return Optional.empty();
        }
        return Optional.of(Optional.ofNullable(ResourceLocation.tryParse(args.get("icon").getAsString()))
            .orElseThrow(AccessStatePaths::invalid));
    }

    static Set<UUID> uuids(JsonObject args, String key) {
        Set<UUID> ids = new LinkedHashSet<>();
        args.getAsJsonArray(key).forEach(value -> ids.add(uuid(value.getAsString())));
        return ids;
    }

    private static Set<UUID> without(Set<UUID> from, Set<UUID> taken) {
        Set<UUID> rest = new HashSet<>(from);
        rest.removeAll(taken);
        return rest;
    }

    static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
    }

    private static OperationRegistry.Refused invalid() {
        return new OperationRegistry.Refused("invalid_arguments");
    }
}
