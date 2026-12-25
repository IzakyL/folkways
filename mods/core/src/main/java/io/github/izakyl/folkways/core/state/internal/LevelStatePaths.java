package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Inherited;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.engine.operation.TrialEffects;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What the colony, a group or a single member sets, as state paths. A path holds only what its own level sets, with None
 * for following the level above; {@code effective} beside it tells what holds there and which level it comes from.
 */
final class LevelStatePaths {

    static final String COLONY = "colony";
    private static final String RESIDENT = "resident";
    private static final String RESIDENT_GROUP = "resident_group";
    private static final String FACILITY = "facility";
    private static final String FACILITY_GROUP = "facility_group";
    private static final String PREVIEW = "folkways.assistant.preview.";
    private static final List<String> SETTINGS = List.of("equipment", "hours", "engage");
    private static final String NO_PROFILE = "none";

    private LevelStatePaths() {
    }

    static void register(StateRegistry registry) {
        var operations = registry.operations();
        var access = ActionTools.fields("kind:string", "id:string", "side:string", "mode:string", "members:array",
            "groups:array");
        AccessStatePaths.strings(access, "members");
        AccessStatePaths.strings(access, "groups");
        operations.registerInternal(new OperationRegistry.Spec(QueryRegistry.spec("set_operators",
            "Set who may use a facility or a facility group, or what a resident, a resident group or the colony may use.",
            access, "kind", "id", "side"), "settings", false, true), LevelStatePaths::operators);
        var setting = ActionTools.fields("kind:string", "id:string", "setting:string");
        setting.add("value", new JsonObject());
        operations.registerInternal(new OperationRegistry.Spec(QueryRegistry.spec("set_resident_setting",
            "Set equipment, working hours or the answer to threats for a resident, a group or the colony.",
            setting, "kind", "id", "setting"), "settings", false, true), LevelStatePaths::setting);

        access(registry, "residents/*/facilities", RESIDENT, false);
        access(registry, "resident_groups/*/facilities", RESIDENT_GROUP, false);
        access(registry, "colony/facilities", COLONY, false);
        access(registry, "facilities/*/operators", FACILITY, true);
        access(registry, "facility_groups/*/operators", FACILITY_GROUP, true);
        for (String name : SETTINGS) {
            setting(registry, "residents/*/" + name, RESIDENT, name);
            setting(registry, "resident_groups/*/" + name, RESIDENT_GROUP, name);
            setting(registry, "colony/" + name, COLONY, name);
        }
        for (String pattern : List.of("residents/*/effective", "resident_groups/*/effective", "facilities/*/effective",
                "facility_groups/*/effective", "colony/effective", "equipment_profiles/*")) {
            registry.registerRead(pattern, keys -> { });
        }
    }

    private static JsonObject target(String kind, List<String> keys) {
        JsonObject args = StateTools.arguments("kind", kind);
        args.addProperty("id", keys.isEmpty() ? COLONY : keys.getFirst());
        return args;
    }

    private static void access(StateRegistry registry, String pattern, String kind, boolean facilitySide) {
        Function<List<String>, JsonObject> target = keys -> {
            JsonObject args = target(kind, keys);
            args.addProperty("side", facilitySide ? FACILITY : RESIDENT);
            return args;
        };
        registry.register(pattern, keys -> { }, (keys, value) -> {
            JsonObject given = StateTools.object(value);
            given.entrySet().removeIf(entry -> entry.getValue().isJsonNull());
            JsonObject args = target.apply(keys);
            JsonElement mode = given.remove("mode");
            boolean only = new JsonPrimitive("only").equals(mode);
            if (!only && !new JsonPrimitive("all").equals(mode)) {
                throw invalid();
            }
            args.add("mode", mode);
            for (String list : List.of("members", "groups")) {
                JsonElement ids = given.remove(listed(facilitySide, list.equals("groups")));
                args.add(list, ids == null ? new JsonArray() : ids);
            }
            if (!given.isEmpty()) {
                throw invalid();
            }
            return new StateRegistry.Operation("set_operators", args);
        }, (keys, value) -> new StateRegistry.Operation("set_operators", target.apply(keys)),
            StateRegistry.Footprint.GLOBAL);
    }

    private static void setting(StateRegistry registry, String pattern, String kind, String name) {
        Function<List<String>, JsonObject> target = keys -> {
            JsonObject args = target(kind, keys);
            args.addProperty("setting", name);
            return args;
        };
        registry.register(pattern, keys -> { }, (keys, value) -> {
            JsonObject args = target.apply(keys);
            args.add("value", value);
            return new StateRegistry.Operation("set_resident_setting", args);
        }, (keys, value) -> new StateRegistry.Operation("set_resident_setting", target.apply(keys)),
            StateRegistry.Footprint.GLOBAL);
    }

    // The lists are named after what is on them: a facility lists residents, and a resident facilities.
    private static String listed(boolean facilitySide, boolean groups) {
        return facilitySide ? groups ? "resident_groups" : "residents" : groups ? "facility_groups" : "facilities";
    }

    // --- reads

    static void capture(StateContext context, Map<String, JsonElement> values) {
        Colony colony = context.colony();
        colony.residents().forEach(resident ->
            residentSide(colony, resident.id()).forEach((key, value) ->
                values.put("residents/" + resident.id() + "/" + key, value)));
        ResidentGroups.read(colony).groups().keySet().forEach(group -> {
            String path = "resident_groups/" + group + "/";
            residentSide(colony, group).forEach((key, value) -> values.put(path + key, value));
            work(colony, group, path, values);
        });
        FacilityGroups.read(colony).groups().keySet().forEach(group ->
            facilitySide(colony, group, "facility_groups/" + group, values));
        residentSide(colony, GroupTree.COLONY).forEach((key, value) -> values.put("colony/" + key, value));
        work(colony, GroupTree.COLONY, "colony/", values);
        profiles(colony).forEach(profile -> values.put("equipment_profiles/" + profile.id(),
            StateTools.arguments("name", profile.name())));
    }

    static void facilitySide(Colony colony, UUID scope, String path, Map<String, JsonElement> values) {
        values.put(path + "/operators", own(colony, scope, true));
        JsonObject effective = new JsonObject();
        effective.add("operators", effective(colony, scope, true));
        values.put(path + "/effective", effective);
    }

    /** What a level on the residents' side sets itself, and what holds there. */
    static Map<String, JsonElement> residentSide(Colony colony, UUID scope) {
        ResidentSettings settings = ResidentSettings.read(colony);
        JsonObject effective = new JsonObject();
        effective.add("facilities", effective(colony, scope, false));
        for (String name : SETTINGS) {
            Inherited<JsonElement> held = held(settings, scope, name);
            JsonObject told = new JsonObject();
            told.add("value", held.value());
            told.addProperty("from", path(colony, held.from(), false));
            effective.add(name, told);
        }
        // A resident's vocations are told with its levels, which only a loaded one has.
        if (!ResidentGroups.assignable(colony, scope)) {
            JsonObject work = new JsonObject();
            for (Vocation vocation : Vocations.all()) {
                WorkRule rule = settings.work(scope, vocation.id());
                JsonObject told = new JsonObject();
                told.addProperty("allowed", rule.allowed().orElse(vocation.defaultAllowed()));
                told.addProperty("keenness", rule.priority().orElse(vocation.defaultPriority()).number());
                work.add(vocation.id().toString(), told);
            }
            effective.add("work", work);
        }
        return Map.of("facilities", own(colony, scope, false),
            "equipment", own(settings, scope, "equipment"),
            "hours", own(settings, scope, "hours"),
            "engage", own(settings, scope, "engage"),
            "effective", effective);
    }

    private static void work(Colony colony, UUID scope, String path, Map<String, JsonElement> values) {
        var rules = ResidentSettings.read(colony).own(scope).work();
        for (Vocation vocation : Vocations.all()) {
            values.put(path + "work/" + StateRegistry.segment(vocation.id().toString()),
                rule(rules.getOrDefault(vocation.id(), WorkRule.FOLLOW)));
        }
    }

    static JsonElement rule(WorkRule rule) {
        if (rule.follows()) {
            return JsonNull.INSTANCE;
        }
        JsonObject told = new JsonObject();
        told.add("allowed", rule.allowed().<JsonElement>map(JsonPrimitive::new).orElse(JsonNull.INSTANCE));
        told.add("keenness", rule.priority().<JsonElement>map(keenness -> new JsonPrimitive(keenness.number()))
            .orElse(JsonNull.INSTANCE));
        return told;
    }

    private static JsonElement own(Colony colony, UUID scope, boolean facilitySide) {
        return Operators.read(colony).own(scope, facilitySide).<JsonElement>map(access -> value(access, facilitySide))
            .orElse(JsonNull.INSTANCE);
    }

    private static JsonObject effective(Colony colony, UUID scope, boolean facilitySide) {
        Inherited<Access> held = Operators.read(colony).access(scope, facilitySide);
        JsonObject told = value(held.value(), facilitySide);
        // Facilities have no level for the whole colony: where nothing is set, it comes from nowhere.
        told.addProperty("from", unset(held, facilitySide) ? null : path(colony, held.from(), facilitySide));
        return told;
    }

    private static boolean unset(Inherited<?> held, boolean facilitySide) {
        return facilitySide && held.from().equals(GroupTree.COLONY);
    }

    private static JsonObject value(Access access, boolean facilitySide) {
        JsonObject value = StateTools.arguments("mode", access.limited() ? "only" : "all");
        if (!access.equals(Access.OPEN)) {
            value.add(listed(facilitySide, false), AccessStatePaths.ids(access.members()));
            value.add(listed(facilitySide, true), AccessStatePaths.ids(access.groups()));
        }
        return value;
    }

    private static JsonElement own(ResidentSettings settings, UUID scope, String name) {
        ResidentSettings.Level level = settings.own(scope);
        Optional<JsonElement> set = switch (name) {
            case "equipment" -> level.equipment().map(LevelStatePaths::equipment);
            case "hours" -> level.hours().map(hours -> new JsonPrimitive(hours.toString()));
            default -> level.engage().map(JsonPrimitive::new);
        };
        return set.orElse(JsonNull.INSTANCE);
    }

    private static Inherited<JsonElement> held(ResidentSettings settings, UUID scope, String name) {
        return switch (name) {
            case "equipment" -> told(settings.equipment(scope), LevelStatePaths::equipment);
            case "hours" -> told(settings.hours(scope), hours -> new JsonPrimitive(hours.toString()));
            default -> told(settings.engage(scope), JsonPrimitive::new);
        };
    }

    private static <T> Inherited<JsonElement> told(Inherited<T> held, Function<T, JsonElement> value) {
        return new Inherited<>(value.apply(held.value()), held.from());
    }

    private static JsonElement equipment(Optional<UUID> profile) {
        return new JsonPrimitive(profile.map(UUID::toString).orElse(NO_PROFILE));
    }

    private static String path(Colony colony, UUID scope, boolean facilitySide) {
        if (scope.equals(GroupTree.COLONY)) {
            return COLONY;
        }
        boolean group = AccessStatePaths.tree(colony, facilitySide).groups().containsKey(scope);
        return listed(!facilitySide, group) + "/" + scope;
    }

    private static List<EquipmentProfile> profiles(Colony colony) {
        return colony.service(EquipmentProfiles.ID, EquipmentProfiles.class).map(EquipmentProfiles::all)
            .orElse(List.of());
    }

    // --- writes

    /** The level a change is for, checked to exist. */
    private static UUID level(StateContext context, JsonObject args) {
        Colony colony = context.colony();
        String id = args.get("id").getAsString();
        String kind = args.get("kind").getAsString();
        if (kind.equals(COLONY)) {
            return GroupTree.COLONY;
        }
        if (kind.equals(FACILITY)) {
            return FacilityTools.find(context, id).map(Operating::id).orElseThrow(LevelStatePaths::invalid);
        }
        UUID scope = AccessStatePaths.uuid(id);
        boolean known = kind.equals(RESIDENT) ? ResidentGroups.assignable(colony, scope)
            : AccessStatePaths.tree(colony, kind.equals(FACILITY_GROUP)).groups().containsKey(scope);
        if (!known) {
            throw invalid();
        }
        return scope;
    }

    static Component title(StateContext context, UUID scope, boolean facilitySide) {
        Colony colony = context.colony();
        if (scope.equals(GroupTree.COLONY)) {
            return Component.translatable(PREVIEW + COLONY);
        }
        GroupTree tree = AccessStatePaths.tree(colony, facilitySide);
        return tree.groups().containsKey(scope) ? AccessStatePaths.groupTitle(tree, facilitySide, scope)
            : AccessStatePaths.memberName(context, scope, facilitySide);
    }

    private static OperationRegistry.Plan operators(StateContext context, JsonObject args) {
        Colony colony = context.colony();
        boolean facilitySide = args.get("side").getAsString().equals(FACILITY);
        UUID scope = level(context, args);
        Optional<Access> chosen = !args.has("mode") ? Optional.empty()
            : Optional.of(new Access(args.get("mode").getAsString().equals("only"),
                AccessStatePaths.uuids(args, "members"), AccessStatePaths.uuids(args, "groups")));
        if (!Operators.settable(colony, scope, facilitySide)
                || chosen.filter(access -> !Operators.accepts(colony, scope, facilitySide, access)).isPresent()) {
            throw invalid();
        }
        Operators current = Operators.read(colony);
        Inherited<Access> above = scope.equals(GroupTree.COLONY) ? new Inherited<>(Access.OPEN, GroupTree.COLONY)
            : current.access(AccessStatePaths.tree(colony, facilitySide).above(scope), facilitySide);
        Function<Access, Component> words = access -> words(context, access, facilitySide);
        MutableComponent summary = AccessStatePaths.titled(title(context, scope, facilitySide));
        AccessStatePaths.changed(summary, "folkways.operators." + (facilitySide ? "residents." : "") + "title",
            chosenWords(context, scope, facilitySide, current.own(scope, facilitySide), above, words),
            chosenWords(context, scope, facilitySide, chosen, above, words));
        AccessStatePaths.effects(context, summary, target -> Operators.set(target, scope, facilitySide, chosen));
        return AccessStatePaths.plan(summary, args, own(colony, scope, facilitySide).toString(),
            () -> Operators.set(colony, scope, facilitySide, chosen));
    }

    private static Component words(StateContext context, Access access, boolean facilitySide) {
        if (access.equals(Access.OPEN)) {
            return Component.translatable(PREVIEW + (facilitySide ? "all_residents" : "all_facilities"));
        }
        if (access.shut()) {
            return Component.translatable(PREVIEW + (facilitySide ? "no_residents" : "no_facilities"));
        }
        MutableComponent names = Component.empty();
        for (Set<UUID> listed : List.of(access.groups(), access.members())) {
            listed.stream().sorted().forEach(id -> names.append(names.getSiblings().isEmpty() ? "" : ", ")
                .append(title(context, id, !facilitySide)));
        }
        return Component.translatable(PREVIEW + (access.limited() ? "only" : facilitySide ? "all_residents.kept"
            : "all_facilities.kept"), names);
    }

    // What a level sets, or whom it follows and what that comes to.
    private static <T> Component chosenWords(StateContext context, UUID scope, boolean facilitySide,
            Optional<T> own, Inherited<T> above, Function<T, Component> words) {
        return own.map(words).orElseGet(() -> scope.equals(GroupTree.COLONY) || unset(above, facilitySide)
            ? Component.translatable(PREVIEW + "default", words.apply(above.value()))
            : Component.translatable(PREVIEW + "follow", title(context, above.from(), facilitySide),
                words.apply(above.value())));
    }

    private static OperationRegistry.Plan setting(StateContext context, JsonObject args) {
        Colony colony = context.colony();
        UUID scope = level(context, args);
        String name = args.get("setting").getAsString();
        Optional<JsonElement> value = Optional.ofNullable(args.get("value"));
        ResidentSettings settings = ResidentSettings.read(colony);
        ResidentSettings.Level own = settings.own(scope);
        UUID over = scope.equals(GroupTree.COLONY) ? scope : ResidentGroups.read(colony).above(scope);
        boolean top = scope.equals(GroupTree.COLONY);
        MutableComponent summary = AccessStatePaths.titled(title(context, scope, false));
        String what = PREVIEW + name;
        BooleanSupplier apply;
        switch (name) {
            case "equipment" -> {
                Optional<Optional<UUID>> chosen = value.map(given -> profile(colony, given));
                Function<Optional<UUID>, Component> words = profile -> profile.<Component>map(id ->
                    profiles(colony).stream().filter(one -> one.id().equals(id)).findFirst()
                        .map(one -> Component.literal(one.name())).orElseGet(() -> Component.literal(id.toString())))
                    .orElseGet(() -> Component.translatable(PREVIEW + "no_equipment"));
                Inherited<Optional<UUID>> above = top ? new Inherited<>(Optional.empty(), scope) : settings.equipment(over);
                AccessStatePaths.changed(summary, what,
                    chosenWords(context, scope, false, own.equipment(), above, words),
                    chosenWords(context, scope, false, chosen, above, words));
                refuseUnfit(context, scope, chosen);
                Trial trial = new Trial(colony);
                ResidentSettings.edit(trial, scope, level -> level.equipment(chosen));
                TrialEffects.misarmed(colony, context.server(), trial)
                    .ifPresent(line -> summary.append("\n").append(line));
                apply = () -> {
                    if (chosen.isPresent() && ResidentGroups.assignable(colony, scope)) {
                        // Checks a loaded resident against the profile, as the equipment page does.
                        try {
                            EquipmentProfiles.of(colony).assign(List.of(scope), chosen.get());
                            return true;
                        } catch (IllegalArgumentException unfit) {
                            return false;
                        }
                    }
                    return ResidentSettings.edit(colony, scope, level -> level.equipment(chosen));
                };
            }
            case "hours" -> {
                Optional<WorkingHours> chosen = value.map(LevelStatePaths::hours);
                Inherited<WorkingHours> above = top ? new Inherited<>(WorkingHours.FLEXIBLE, scope) : settings.hours(over);
                AccessStatePaths.changed(summary, what,
                    chosenWords(context, scope, false, own.hours(), above, WorkingHours::words),
                    chosenWords(context, scope, false, chosen, above, WorkingHours::words));
                apply = () -> ResidentSettings.edit(colony, scope, level -> level.hours(chosen));
            }
            case "engage" -> {
                Optional<Boolean> chosen = value.map(LevelStatePaths::flag);
                Function<Boolean, Component> words = fight ->
                    Component.translatable(PREVIEW + (fight ? "engage.fight" : "engage.flee"));
                Inherited<Boolean> above = top ? new Inherited<>(true, scope) : settings.engage(over);
                AccessStatePaths.changed(summary, what,
                    chosenWords(context, scope, false, own.engage(), above, words),
                    chosenWords(context, scope, false, chosen, above, words));
                apply = () -> ResidentSettings.edit(colony, scope, level -> level.engage(chosen));
            }
            default -> throw invalid();
        }
        return AccessStatePaths.plan(summary, args, own(settings, scope, name).toString(), apply);
    }

    // One resident's own choice is refused with the reason; a group's is only explained, as others in it may manage.
    private static void refuseUnfit(StateContext context, UUID scope, Optional<Optional<UUID>> chosen) {
        Colony colony = context.colony();
        if (!ResidentGroups.assignable(colony, scope)) {
            return;
        }
        chosen.flatMap(profile -> profile).flatMap(id -> EquipmentProfiles.of(colony).get(id))
            .flatMap(profile -> EquipmentProfiles.of(colony).misfit(scope, profile)).ifPresent(reason -> {
                throw new OperationRegistry.Refused("unusable_weapon", reason);
            });
    }

    private static Optional<UUID> profile(Colony colony, JsonElement value) {
        String text = text(value);
        if (text.equals(NO_PROFILE)) {
            return Optional.empty();
        }
        UUID id = AccessStatePaths.uuid(text);
        if (profiles(colony).stream().noneMatch(profile -> profile.id().equals(id))) {
            throw invalid();
        }
        return Optional.of(id);
    }

    private static WorkingHours hours(JsonElement value) {
        try {
            WorkingHours hours = WorkingHours.parse(text(value));
            if (!hours.equals(WorkingHours.INHERIT)) {
                return hours;
            }
        } catch (IllegalArgumentException malformed) {
            // Refused below.
        }
        throw invalid();
    }

    private static boolean flag(JsonElement value) {
        if (value instanceof JsonPrimitive primitive && primitive.isBoolean()) {
            return primitive.getAsBoolean();
        }
        throw invalid();
    }

    private static String text(JsonElement value) {
        if (value instanceof JsonPrimitive primitive && primitive.isString()) {
            return primitive.getAsString();
        }
        throw invalid();
    }

    private static OperationRegistry.Refused invalid() {
        return new OperationRegistry.Refused("invalid_arguments");
    }
}
