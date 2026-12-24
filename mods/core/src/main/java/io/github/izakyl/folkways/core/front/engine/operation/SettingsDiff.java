package io.github.izakyl.folkways.core.front.engine.operation;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.GroupTree.Group;
import io.github.izakyl.folkways.core.facility.api.Inherited;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.api.ui.PriorityCells;
import io.github.izakyl.folkways.core.front.api.ui.Proposal;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * What a trial changes about a colony, in words: only where it ends up differing, however it got there. What goes
 * with a deleted group by itself is told by the deletion alone.
 */
final class SettingsDiff {
    private static final String KEY = "folkways.draft.";
    // Names past this many are counted rather than told.
    private static final int NAMED = 6;

    /** One difference; {@code scopes} and {@code keys} are the levels it is at and what about them it changes. */
    record Line(Set<UUID> scopes, Set<String> keys, Component said) {
    }

    private record Turn(String from, String to) {
    }

    private final Colony colony;
    // The colony as the deletions alone would leave it, to compare the rest with.
    private final Trial was;
    private final Trial now;
    private final MinecraftServer server;
    private final List<Line> lines = new ArrayList<>();

    private SettingsDiff(Trial now, MinecraftServer server) {
        this.colony = now.colony();
        this.was = new Trial(colony);
        this.now = now;
        this.server = server;
    }

    static List<Line> of(Trial now, MinecraftServer server, Map<UUID, Map<String, Proposal>> proposals) {
        SettingsDiff diff = new SettingsDiff(now, server);
        diff.groups(false);
        diff.groups(true);
        diff.settings();
        diff.access(false);
        diff.access(true);
        diff.proposals(proposals);
        return diff.lines;
    }

    // ---------------------------------------------------------------- words

    static Component field(String key) {
        return Component.translatable(KEY + "field." + key);
    }

    /** Whom or what a level is, as the colony given names it. */
    static Component who(Colony colony, MinecraftServer server, UUID scope, boolean facilities) {
        if (scope.equals(GroupTree.COLONY)) {
            return Component.translatable("folkways.level.colony");
        }
        GroupTree tree = tree(colony, facilities);
        if (tree.groups().containsKey(scope)) {
            return Component.translatable(KEY + "group", tree.path(scope));
        }
        return facilities ? Operations.find(colony, scope).map(facility -> facility.shownTitle(colony))
            .orElseGet(() -> head(scope)) : Residents.name(colony, server, scope);
    }

    private static Component head(UUID id) {
        return Component.literal(id.toString().substring(0, 8));
    }

    private static GroupTree tree(Colony colony, boolean facilities) {
        return facilities ? FacilityGroups.read(colony) : ResidentGroups.read(colony);
    }

    private static Component place(GroupTree tree, Optional<UUID> group, String none) {
        return group.<Component>map(id -> Component.literal(tree.path(id)))
            .orElseGet(() -> Component.translatable("folkways.groups." + none));
    }

    static Component names(Collection<Component> names) {
        Component separator = Component.translatable("folkways.vocation_group.separator");
        List<Component> all = List.copyOf(names);
        return all.size() <= NAMED ? ComponentUtils.formatList(all, separator)
            : Component.translatable(KEY + "names", ComponentUtils.formatList(all.subList(0, NAMED), separator),
                all.size());
    }

    private void turned(Set<UUID> scopes, Set<String> keys, Component who, Component what, Component from, Component to) {
        lines.add(new Line(scopes, keys, Component.translatable(KEY + "line", who, what, from, to)));
    }

    // ---------------------------------------------------------------- groups

    private void groups(boolean facilities) {
        GroupTree left = tree(now, facilities);
        for (UUID group : List.copyOf(tree(was, facilities).groups().keySet())) {
            if (!left.groups().containsKey(group)) {
                lines.add(new Line(Set.of(), Set.of(), Component.translatable(KEY + "deleted",
                    tree(colony, facilities).path(group))));
                if (facilities) {
                    FacilityGroups.delete(was, group);
                } else {
                    ResidentGroups.delete(was, group);
                }
            }
        }
        GroupTree before = tree(was, facilities);
        for (Group group : left.groups().values()) {
            Group old = before.groups().get(group.id());
            if (old == null) {
                lines.add(new Line(Set.of(group.id()), Set.of("name"),
                    Component.translatable(KEY + "created", left.path(group.id()))));
                continue;
            }
            Component who = Component.translatable(KEY + "group", before.path(group.id()));
            if (!old.name().equals(group.name())) {
                turned(Set.of(group.id()), Set.of("name"), who, field("name"), Component.literal(old.name()),
                    Component.literal(group.name()));
            }
            if (!old.icon().equals(group.icon())) {
                turned(Set.of(group.id()), Set.of("name"), who, field("icon"), icon(old.icon()), icon(group.icon()));
            }
            if (!old.parent().equals(group.parent())) {
                turned(Set.of(group.id()), Set.of("name"), who, Component.translatable("folkways.groups.parent"),
                    place(before, old.parent(), "top"), place(left, group.parent(), "top"));
            }
        }
        Set<UUID> members = new LinkedHashSet<>();
        before.groups().values().forEach(group -> members.addAll(group.members()));
        left.groups().values().forEach(group -> members.addAll(group.members()));
        // Those who go the same way are told together.
        Map<List<Optional<UUID>>, Set<UUID>> moves = new LinkedHashMap<>();
        for (UUID member : members) {
            Optional<UUID> from = before.groupOf(member).map(Group::id), to = left.groupOf(member).map(Group::id);
            if (!from.equals(to)) {
                moves.computeIfAbsent(List.of(from, to), ignored -> new LinkedHashSet<>()).add(member);
            }
        }
        moves.forEach((way, moved) -> turned(moved, Set.of("group"),
            names(moved.stream().map(id -> who(now, server, id, facilities)).toList()),
            Component.translatable("folkways.groups.in"), place(before, way.getFirst(), "none"),
            place(left, way.getLast(), "none")));
    }

    private static Component icon(Optional<ResourceLocation> icon) {
        return icon.map(id -> BuiltInRegistries.ITEM.get(id).getDescription())
            .orElseGet(() -> Component.translatable("folkways.level.default"));
    }

    // ---------------------------------------------------------------- settings

    private void settings() {
        ResidentSettings before = ResidentSettings.read(was), after = ResidentSettings.read(now);
        Set<UUID> scopes = new LinkedHashSet<>(List.of(GroupTree.COLONY));
        scopes.addAll(ResidentGroups.read(now).groups().keySet());
        now.residents().forEach(resident -> scopes.add(resident.id()));
        for (UUID scope : scopes) {
            setting(scope, "equipment", before.own(scope).equipment(), after.own(scope).equipment(),
                ResidentSettings::equipment, this::equipment);
            setting(scope, "engage", before.own(scope).engage(), after.own(scope).engage(),
                ResidentSettings::engage, on -> Component.translatable("folkways.level.engage." + (on ? "engage" : "flee")));
            setting(scope, "hours", before.own(scope).hours(), after.own(scope).hours(),
                ResidentSettings::hours, hours -> hours.brief());
            work(scope, before, after);
        }
    }

    private Component equipment(Optional<UUID> profile) {
        return profile.flatMap(EquipmentProfiles.of(colony)::get).map(EquipmentProfile::name)
            .<Component>map(Component::literal).orElseGet(() -> Component.translatable("folkways.level.equipment.none"));
    }

    private <T> void setting(UUID scope, String key, Optional<T> from, Optional<T> to,
            BiFunction<ResidentSettings, UUID, Inherited<T>> held, Function<T, Component> words) {
        if (!from.equals(to)) {
            turned(Set.of(scope), Set.of(key), who(now, server, scope, false),
                Component.translatable("folkways.level." + key),
                chosen(was, scope, from, held.apply(ResidentSettings.read(was), scope), words),
                chosen(now, scope, to, held.apply(ResidentSettings.read(now), scope), words));
        }
    }

    private static <T> Component chosen(Colony at, UUID scope, Optional<T> own, Inherited<T> held,
            Function<T, Component> words) {
        return own.map(words).orElseGet(() -> followed(at, scope, held.from(), false, words.apply(held.value())));
    }

    // A value a level does not set itself, with where it comes from.
    private static Component followed(Colony at, UUID scope, UUID from, boolean facilities, Component value) {
        return scope.equals(GroupTree.COLONY) ? Component.translatable(KEY + "default", value)
            : Component.translatable(KEY + "follow", from.equals(GroupTree.COLONY)
                ? Component.translatable("folkways.level.colony")
                : Component.literal(tree(at, facilities).path(from)), value);
    }

    private void work(UUID scope, ResidentSettings before, ResidentSettings after) {
        Map<Turn, List<Vocation>> turns = new LinkedHashMap<>();
        Map<Turn, List<Component>> words = new LinkedHashMap<>();
        Optional<Body> body = Residents.of(now, server, scope);
        Map<ResourceLocation, WorkRule> tried = now.personal().getOrDefault(scope, Map.of());
        for (Vocation vocation : Vocations.all()) {
            WorkRule from, to;
            if (tried.containsKey(vocation.id()) && body.isPresent()) {
                from = WorkLevel.of(body.get()).own(vocation);
                to = tried.get(vocation.id());
            } else {
                from = before.own(scope).work().getOrDefault(vocation.id(), WorkRule.FOLLOW);
                to = after.own(scope).work().getOrDefault(vocation.id(), WorkRule.FOLLOW);
            }
            if (!from.equals(to)) {
                Component old = standing(was, scope, vocation, from, before), next = standing(now, scope, vocation, to, after);
                Turn turn = new Turn(Component.Serializer.toJson(old, server.registryAccess()),
                    Component.Serializer.toJson(next, server.registryAccess()));
                turns.computeIfAbsent(turn, ignored -> new ArrayList<>()).add(vocation);
                words.put(turn, List.of(old, next));
            }
        }
        turns.forEach((turn, vocations) -> {
            Set<String> keys = new HashSet<>();
            vocations.forEach(vocation -> keys.add(vocation.id().toString()));
            turned(Set.of(scope), keys, who(now, server, scope, false),
                names(vocations.stream().map(vocation -> PriorityCells.vocationName(vocation.id())).toList()),
                words.get(turn).getFirst(), words.get(turn).getLast());
        });
    }

    private static Component standing(Colony at, UUID scope, Vocation vocation, WorkRule own, ResidentSettings settings) {
        WorkRule rule = own.over(settings.work(scope, vocation.id()));
        int priority = rule.priority().orElse(vocation.defaultPriority()).number();
        Component value = PriorityCells.word(rule.allowed().orElse(vocation.defaultAllowed()) ? priority : -priority);
        if (!own.follows()) {
            return value;
        }
        ResidentGroups groups = ResidentGroups.read(at);
        UUID from = scope.equals(GroupTree.COLONY) ? scope : groups.nearest(groups.above(scope), level -> {
            WorkRule set = settings.own(level).work().getOrDefault(vocation.id(), WorkRule.FOLLOW);
            return set.follows() ? null : set;
        }).map(Inherited::from).orElse(GroupTree.COLONY);
        return followed(at, scope, from, false, value);
    }

    // ---------------------------------------------------------------- access

    private void access(boolean facilities) {
        Operators before = Operators.read(was), after = Operators.read(now);
        Set<UUID> scopes = new LinkedHashSet<>(facilities ? after.facilities().keySet() : after.residents().keySet());
        scopes.addAll(facilities ? before.facilities().keySet() : before.residents().keySet());
        for (UUID scope : scopes) {
            // With nothing over it a level that lets everything in is one that sets nothing.
            boolean top = scope.equals(GroupTree.COLONY)
                || facilities && tree(now, true).above(scope).equals(GroupTree.COLONY);
            Optional<Access> from = before.own(scope, facilities).filter(list -> !top || !list.equals(Access.OPEN));
            Optional<Access> to = after.own(scope, facilities).filter(list -> !top || !list.equals(Access.OPEN));
            if (from.equals(to)) {
                continue;
            }
            Component who = who(now, server, scope, facilities);
            Component what = field(facilities ? "residents" : "facilities");
            Component old = mode(was, scope, top || from.isPresent(), before.access(scope, facilities), facilities);
            Component next = mode(now, scope, top || to.isPresent(), after.access(scope, facilities), facilities);
            int told = lines.size();
            if (!old.equals(next)) {
                turned(Set.of(scope), Set.of("access"), who, what, old, next);
            }
            // Following again, the level no longer has a list of its own to tell of.
            to.ifPresent(list -> {
                Access held = before.access(scope, facilities).value();
                listed(scope, who, what, "added", entries(list, held, facilities));
                listed(scope, who, what, "removed", entries(held, list, facilities));
            });
            // An own list just like the one followed still stops following it.
            if (told == lines.size()) {
                turned(Set.of(scope), Set.of("access"), who, what, old, next);
            }
        }
    }

    private void listed(UUID scope, Component who, Component what, String how, List<Component> entries) {
        if (!entries.isEmpty()) {
            lines.add(new Line(Set.of(scope), Set.of("access"),
                Component.translatable(KEY + how, who, what, names(entries))));
        }
    }

    private static Component mode(Colony at, UUID scope, boolean own, Inherited<Access> held, boolean facilities) {
        Component value = Component.translatable(KEY + (held.value().shut() ? "access.nobody."
            : held.value().limited() ? "access.limited." : "access.open.") + (facilities ? "residents" : "facilities"));
        return own ? value : followed(at, scope, held.from(), facilities, value);
    }

    // The entries the first list has over the second.
    private List<Component> entries(Access list, Access less, boolean facilities) {
        List<Component> entries = new ArrayList<>();
        list.groups().stream().filter(id -> !less.groups().contains(id)).sorted()
            .forEach(id -> entries.add(who(now, server, id, !facilities)));
        list.members().stream().filter(id -> !less.members().contains(id)).sorted()
            .forEach(id -> entries.add(who(now, server, id, !facilities)));
        return entries;
    }

    // ---------------------------------------------------------------- residents themselves

    private void proposals(Map<UUID, Map<String, Proposal>> proposals) {
        proposals.forEach((resident, each) -> Residents.of(now, server, resident).ifPresent(body -> {
            for (Proposal proposal : each.values()) {
                CompoundTag from = proposal.now().apply(body);
                if (!from.equals(proposal.value())) {
                    // Told by the name the player knows it by.
                    turned(Set.of(resident), Set.of(proposal.key()), Residents.name(colony, server, resident),
                        proposal.field(), proposal.words().apply(from), proposal.words().apply(proposal.value()));
                }
            }
        }));
    }
}
