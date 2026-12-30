package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** Colony-owned actual membership; player shortcut selections belong to the RTS client. */
public final class UnitGroups {
    public static final int MAX_LOOT_SIDE = 128;

    final Colony colony;
    final MinecraftServer server;
    final ResidentCommands commands;
    private final Map<UUID, UnitGroup> groups = new LinkedHashMap<>();
    private final Map<UUID, UnitGroup> membership = new LinkedHashMap<>();
    private final Map<UUID, Map<String, WeaponRules.Rule>> residentRules = new LinkedHashMap<>();
    // The dimension each member last stood in on its own feet, and where a transfer said it would set the member down.
    private final Map<UUID, ResourceKey<Level>> places = new HashMap<>();
    private final Map<UUID, WorldPos> landings = new HashMap<>();

    public Map<String, WeaponRules.Rule> weaponRules(UUID resident) {
        return residentRules.getOrDefault(resident, Map.of());
    }

    void weaponRule(UUID resident, String weapon, WeaponRules.Rule rule) {
        var rules = new LinkedHashMap<>(weaponRules(resident));
        rules.put(weapon, rule);
        residentRules.put(resident, Map.copyOf(rules));
    }

    UnitGroups(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.server = server;
        commands = ResidentCommands.of(colony);
        Set<UUID> roster = roster();
        Reader kept = Reader.of(colony.kept(GroupContent.ID));
        if (kept.keys().isEmpty()) {
            return;
        }
        for (Reader saved : kept.children("residentRules")) {
            saved.uuid("id").filter(roster::contains).ifPresent(id ->
                saved.blob("rules").ifPresent(rules -> residentRules.put(id, WeaponRules.read(rules))));
        }
        for (Reader saved : kept.requiredChildren("groups")) {
            saved.uuid("id")
                .filter(id -> !groups.containsKey(id))
                .ifPresent(
                id -> {
                    UnitGroup group = new UnitGroup(this, id);
                    saved.requiredUuids("members").stream()
                        .filter(roster::contains)
                        .filter(member -> !membership.containsKey(member))
                        .forEach(
                        member -> {
                            group.members.add(member);
                            membership.put(member, group);
                        });
                    if (!group.members.isEmpty()) {
                        group.aboard = saved.uuid("aboard").orElse(null);
                        formation(saved).ifPresent(value -> group.formation = value);
                        for (Reader pod : saved.children("pods")) {
                            pod.uuid("resident").filter(group.members::contains).ifPresent(member ->
                                pod.uuid("vehicle").ifPresent(vehicle -> group.pods.put(member, vehicle)));
                        }
                        groups.put(id, group);
                    }
                });
        }
    }

    public static UnitGroups of(Colony colony) {
        return colony.service(GroupContent.ID, UnitGroups.class).orElseThrow();
    }

    public Optional<UnitGroup> group(UUID id) {
        requireServerThread();
        return Optional.ofNullable(groups.get(id));
    }

    public Optional<UnitGroup> ofResident(UUID resident) {
        requireServerThread();
        return Optional.ofNullable(membership.get(resident));
    }

    /** A client selection becomes actual membership only after its complete command is accepted. */
    public UnitGroup commandSelection(Collection<? extends Body> residents, List<Deployment> route, boolean patrol) {
        requireServerThread();
        List<Body> people = residents.stream().map(body -> (Body) body).distinct().toList();
        if (people.isEmpty()
            || route.isEmpty()
            || (!patrol && route.size() != 1)
            || (patrol && (route.size() < 2 || route.size() > 16))) {
            throw new IllegalArgumentException("invalid selection route");
        }
        people.forEach(this::validate);
        return apply(people, group -> {
            group.validateSelection(people, route);
            if (patrol) {
                group.patrol(route);
            } else {
                group.move(route.get(0));
            }
        });
    }

    /** Point intent: the click is the logical captain, with an optional prefix followed by a cycle. */
    public boolean commandSelectionPoints(
        List<Body> residents, List<WorldPos> points, int cycleStart, boolean attackMove) {
        requireServerThread();
        List<Body> people = residents.stream().distinct().toList();
        people.forEach(this::validate);
        PointRoute route = new PointRoute(this, people, points, cycleStart, false, attackMove);
        return startSelectionPoints(people, route);
    }

    /** Validate the initial assignments before taking over the selected residents' commands. */
    public UnitGroup lootSelection(List<Body> residents, BlockPos first, BlockPos second) {
        return lootSelection(residents, first, second, null);
    }

    public UnitGroup lootSelection(List<Body> residents, BlockPos first, BlockPos second, @Nullable UUID issuer) {
        requireServerThread();
        var people = selection(residents);
        var task = new AreaLoot(this, people.get(0), first, second, issuer);
        return apply(people, group -> group.startLoot(task, people));
    }

    /** Each Ctrl click is committed immediately; only the squad's complete ground roster can extend its queue. */
    public boolean appendSelectionPoint(List<Body> residents, WorldPos point, boolean attackMove) {
        requireServerThread();
        List<Body> people = residents.stream().distinct().toList();
        if (people.isEmpty()) {
            throw new IllegalArgumentException("point queues require members");
        }
        people.forEach(this::validate);
        UnitGroup existing = membership.get(people.get(0).id());
        Set<UUID> selected = people.stream().map(Body::id).collect(Collectors.toSet());
        if (existing != null
            && existing.hasPointQueue()
            && existing.groundMembers(people.get(0).mob().level()).equals(selected)
            && people.stream().allMatch(body -> membership.get(body.id()) == existing)) {
            if (existing.attackMove() != attackMove) {
                throw new IllegalArgumentException("an appended point must inherit the route's movement mode");
            }
            existing.appendPoint(people, point);
            return true;
        }
        // A changed selection or legacy formation begins a fresh queue. All
        // footing and member validation precedes installing or releasing any command handle.
        return startSelectionPoints(people, new PointRoute(this, people, List.of(point), -1, true, attackMove));
    }

    /** A complete existing squad keeps its identity; a partial selection becomes one new actual squad. */
    public UnitGroup attackSelection(List<Body> residents, Entity target, ServerPlayer commander) {
        return attackSelection(residents, target, Optional.of(commander));
    }

    public UnitGroup attackSelection(List<Body> residents, Entity target, Optional<ServerPlayer> commander) {
        requireServerThread();
        List<Body> people = selection(residents);
        return apply(people, group -> group.startAttack(people, commands.attack(people, target, commander)));
    }

    /** Stop each selected member at its current position. */
    public UnitGroup stopSelection(List<Body> residents) {
        requireServerThread();
        List<Body> people = selection(residents);
        return apply(people, group -> group.stop(people));
    }

    /** Change membership only. An existing complete squad keeps its current command. */
    public UnitGroup form(List<Body> residents) {
        requireServerThread();
        List<Body> people = residents.stream().distinct().toList();
        if (people.isEmpty()) {
            throw new IllegalArgumentException("a squad requires members");
        }
        for (Body body : people) {
            // A docked passenger need not be available for an on-foot order or spatial lookup.
            if (!Vehicles.carried(body)) {
                validate(body);
            } else if (!body.mob().isAlive() || body.mob().isRemoved() || body.mob().getServer() != server
                || body.colonyId().filter(colony.id()::equals).isEmpty() || colony.claimOf(body.id()).isEmpty()) {
                throw new IllegalArgumentException("passengers must belong to this colony");
            }
        }
        return apply(people, false, group -> {});
    }

    private List<Body> selection(List<Body> residents) {
        List<Body> people = residents.stream().distinct().toList();
        if (people.isEmpty()) {
            throw new IllegalArgumentException("squad commands require members");
        }
        people.forEach(this::validate);
        return people;
    }

    private Optional<UnitGroup> exactSelection(List<Body> people, boolean groundOrder) {
        UnitGroup group = membership.get(people.get(0).id());
        Set<UUID> selected = people.stream().map(Body::id).collect(Collectors.toSet());
        return Optional.ofNullable(group)
            .filter(
            existing ->
                (groundOrder ? existing.groundMembers(people.get(0).mob().level()) : existing.members)
                    .equals(selected)
                    && people.stream().allMatch(body -> membership.get(body.id()) == existing));
    }

    /** Transfer membership only once the entire selection has passed command validation. */
    private UnitGroup apply(List<Body> people, Consumer<UnitGroup> action) {
        return apply(people, true, action);
    }

    private UnitGroup apply(List<Body> people, boolean groundOrder, Consumer<UnitGroup> action) {
        var existing = exactSelection(people, groundOrder);
        if (existing.isPresent()) {
            action.accept(existing.get());
            return existing.get();
        }
        UnitGroup group = new UnitGroup(this, UUID.randomUUID());
        ofResident(people.get(0).id()).ifPresent(first -> group.formation = first.formation());
        people.forEach(body -> group.members.add(body.id()));
        groups.put(group.id(), group);
        try {
            action.accept(group);
        } catch (RuntimeException rejected) {
            groups.remove(group.id());
            throw rejected;
        }
        for (Body body : people) {
            UnitGroup previous = membership.put(body.id(), group);
            if (previous != null && previous != group) {
                UUID pod = previous.pods.get(body.id());
                if (pod != null) {
                    group.pods.put(body.id(), pod);
                }
                previous.removeMember(body.id());
                if (previous.members.isEmpty()) {
                    groups.remove(previous.id(), previous);
                }
            }
        }
        save();
        return group;
    }

    private boolean startSelectionPoints(List<Body> people, PointRoute route) {
        apply(people, group -> group.startPoints(route));
        return true;
    }

    /** Keep the selection around an entity until another order replaces this one. */
    public UnitGroup followSelection(List<Body> residents, Entity target, ServerPlayer commander) {
        return followSelection(residents, target, Optional.of(commander.getUUID()));
    }

    public UnitGroup followSelection(List<Body> residents, Entity target, Optional<UUID> commander) {
        requireServerThread();
        List<Body> people = selection(residents);
        var anchor = new SquadAnchor(target.getUUID(), commander);
        return apply(people, group -> group.startFollow(anchor, people));
    }

    /** The members of every squad this player has following them. */
    public Set<UUID> escort(UUID player) {
        requireServerThread();
        return groups.values().stream().filter(group -> group.escorts(player))
            .flatMap(group -> group.groundMembers().stream()).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** End the escort of these residents. A squad only partly named goes on without them. */
    public void dismissEscort(UUID player, Set<UUID> residents) {
        requireServerThread();
        for (UnitGroup group : List.copyOf(groups.values())) {
            if (!group.escorts(player)) continue;
            var dismissed = new LinkedHashSet<>(group.members);
            dismissed.retainAll(residents);
            if (dismissed.isEmpty()) continue;
            if (dismissed.containsAll(group.groundMembers())) {
                group.release();
            } else {
                dismissed.forEach(member -> remove(group, member));
            }
        }
    }

    /**
     * The selection rides a vehicle as one squad: an exact existing squad keeps its identity, a partial one becomes a
     * new squad in the formation its first member's squad held. Commands end; membership and the vehicle are kept.
     */
    public UnitGroup embark(List<Body> residents, UUID vehicle) {
        requireServerThread();
        List<Body> people = selection(residents);
        UnitGroup result = apply(people, false, group -> group.embark(vehicle));
        save();
        return result;
    }

    public void launch(UUID resident, UUID vehicle) {
        ofResident(resident).ifPresent(group -> {
            group.suspend(resident);
            group.pods.put(resident, vehicle);
            save();
        });
    }

    public void landed(UUID resident, UUID vehicle) {
        ofResident(resident).ifPresent(group -> {
            if (group.pods.remove(resident, vehicle)) {
                loaded(resident).ifPresent(body -> arrive(group, body));
                save();
            }
        });
    }

    // A removed pod won't send a landing event. Unloaded passengers may still be flying.
    private void checkPods(UnitGroup group) {
        for (var entry : Map.copyOf(group.pods).entrySet()) {
            loaded(entry.getKey()).ifPresent(body -> {
                Entity ride = body.mob().getVehicle();
                if (ride == null || !ride.getUUID().equals(entry.getValue()) || ride.isRemoved()) {
                    landed(entry.getKey(), entry.getValue());
                }
            });
        }
    }

    public List<UnitGroup> aboard(UUID vehicle) {
        requireServerThread();
        return groups.values().stream().filter(group -> group.vehicles().contains(vehicle)).toList();
    }

    public void disembarked(UnitGroup group) {
        requireGroup(group);
        group.aboard = null;
        group.members.stream().map(this::loaded).flatMap(Optional::stream).forEach(body -> arrive(group, body));
        save();
    }

    /**
     * Squad members a transfer sets down near a place, now or once they get there. Those already in that place's
     * level and off their vehicle settle at once; the others when they appear in it.
     */
    public void arriving(Collection<UUID> residents, WorldPos destination) {
        requireServerThread();
        for (UUID resident : residents) {
            ofResident(resident).ifPresent(group -> {
                landings.put(resident, destination);
                loaded(resident).filter(body -> !riding(body) && destination.in(body.mob().level()))
                    .ifPresent(body -> arrive(group, body));
            });
        }
    }

    /** Every way of being set down ends here: a pod, a vehicle, or anything that moves a member between dimensions. */
    private void arrive(UnitGroup group, Body body) {
        places.put(body.id(), body.mob().level().dimension());
        group.arrived(body, landings.remove(body.id()));
    }

    /** A member that turns up in another dimension has been transferred, whatever did it. */
    private void checkTransfers(UnitGroup group) {
        for (UUID member : List.copyOf(group.members)) {
            if (!group.pods.containsKey(member)) {
                loaded(member).filter(body -> !riding(body)).ifPresent(body -> {
                    var landing = landings.get(member);
                    if (inTransit(body) || landing != null && landing.in(body.mob().level())) {
                        arrive(group, body);
                    } else {
                        places.put(member, body.mob().level().dimension());
                    }
                });
            }
        }
    }

    /** In another dimension but not set down there yet. */
    boolean inTransit(Body body) {
        var before = places.get(body.id());
        return before != null && before != body.mob().level().dimension();
    }

    boolean elsewhere(UUID member, Level level) {
        return loaded(member).map(body -> body.mob().level() != level)
            .orElseGet(() -> places.getOrDefault(member, level.dimension()) != level.dimension());
    }

    // A saddle is no transfer: a mounted member stands on its mount's feet.
    private static boolean riding(Body body) {
        Entity vehicle = body.mob().getVehicle();
        return vehicle != null && !(vehicle instanceof LivingEntity);
    }

    private static Optional<Deployment.Formation> formation(Reader saved) {
        if (saved.decimal("spacing").isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Deployment.Formation(saved.decimal("spacing").orElseThrow(),
                saved.integer("columns").orElse(0)));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    /** Detach only selected members before an explicit individual order takes over. */
    public void releaseSelection(List<Body> residents) {
        requireServerThread();
        List<Body> people = residents.stream().distinct().toList();
        people.forEach(this::validate);
        for (Body body : people) {
            UnitGroup previous = membership.remove(body.id());
            if (previous != null) {
                previous.removeMember(body.id());
                if (previous.members.isEmpty()) {
                    groups.remove(previous.id(), previous);
                }
            }
        }
        save();
    }

    void add(UnitGroup group, Body body) {
        requireGroup(group);
        validate(body);
        UnitGroup previous = membership.get(body.id());
        if (previous == group) {
            return;
        }
        if (previous != null) {
            remove(previous, body.id());
        }
        group.members.add(body.id());
        membership.put(body.id(), group);
        save();
    }

    void remove(UnitGroup group, UUID resident) {
        requireGroup(group);
        group.removeMember(resident);
        membership.remove(resident, group);
        if (group.members.isEmpty()) {
            groups.remove(group.id());
        }
        save();
    }

    public void dissolve(UnitGroup group) {
        requireGroup(group);
        group.release();
        group.members.forEach(member -> membership.remove(member, group));
        group.members.clear();
        groups.remove(group.id(), group);
        save();
    }

    Optional<Body> loaded(UUID resident) {
        for (var level : server.getAllLevels()) {
            var entity = level.getEntity(resident);
            if (entity != null) {
                return Bodies.of(entity)
                    .filter(
                    body ->
                        body.mob().isAlive()
                            && !body.mob().isRemoved()
                            && body.colonyId().filter(colony.id()::equals).isPresent());
            }
        }
        return Optional.empty();
    }

    void tick(MinecraftServer ignored) {
        Set<UUID> roster = roster();
        places.keySet().retainAll(membership.keySet());
        landings.keySet().retainAll(membership.keySet());
        for (UnitGroup group : List.copyOf(groups.values())) {
            for (UUID member : List.copyOf(group.members)) {
                if (!roster.contains(member)) {
                    remove(group, member);
                }
            }
            if (!group.members.isEmpty()) {
                if (!group.pods.isEmpty()) {
                    checkPods(group);
                }
                checkTransfers(group);
                group.tick();
            }
        }
    }

    void clear() {
        groups.values().forEach(UnitGroup::release);
        groups.clear();
        membership.clear();
        places.clear();
        landings.clear();
    }

    void save() {
        colony.keep(
            GroupContent.ID,
            Writer.of()
            .children("residentRules", residentRules.entrySet(), entry -> {
                var row = Writer.of().uuid("id", entry.getKey()).tag();
                row.put("rules", WeaponRules.write(entry.getValue()));
                return row;
            })
            .children(
            "groups",
            groups.values(),
            group -> {
                var row = Writer.of().uuid("id", group.id()).uuids("members", group.members)
                    .uuid("aboard", Optional.ofNullable(group.aboard));
                if (!group.pods.isEmpty()) {
                    row.children("pods", group.pods.entrySet(), pod ->
                        Writer.of().uuid("resident", pod.getKey()).uuid("vehicle", pod.getValue()).tag());
                }
                if (!group.formation.equals(new Deployment.Formation(2))) {
                    row.decimal("spacing", (float) group.formation.spacing())
                        .integer("columns", group.formation.columns());
                }
                return row.tag();
            })
            .tag());
    }

    void requireGroup(UnitGroup group) {
        requireServerThread();
        if (groups.get(group.id()) != group) {
            throw new IllegalStateException("group is no longer active in this colony");
        }
    }

    private Set<UUID> roster() {
        return colony.residents().stream()
            .map(resident -> resident.id())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private void validate(Body body) {
        if (!Commands.commandable(body)
            || loaded(body.id()).filter(found -> found.mob() == body.mob()).isEmpty()
            || colony.claimOf(body.id()).isEmpty()) {
            throw new IllegalArgumentException("groups require loaded commandable residents held by this colony");
        }
    }

    private void requireServerThread() {
        if (!server.isSameThread()) {
            throw new IllegalStateException("unit groups belong to the server thread");
        }
    }
}
