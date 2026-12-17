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
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Collection;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Colony-owned actual membership; player shortcut selections belong to the RTS client. */
public final class UnitGroups {
    public static final int MAX_LOOT_SIDE = 128;

    final Colony colony;
    final MinecraftServer server;
    final ResidentCommands commands;
    private final Map<UUID, UnitGroup> groups = new LinkedHashMap<>();
    private final Map<UUID, UnitGroup> membership = new LinkedHashMap<>();
    private final Map<UUID, Map<String, WeaponRules.Rule>> residentRules = new LinkedHashMap<>();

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

    /** Vehicle routes share the selected-unit ownership and shortcut lifetime. */
    public Vehicles.Result commandVehicle(ServerPlayer player, Entity vehicle, Vehicles.Order order,
                                          boolean append, int cycle) {
        requireServerThread();
        var ownership = CombatSelectionOwnership.of(colony);
        if (!ownership.selectedVehicle(player, vehicle)) {
            return Vehicles.Result.refused("unauthorized");
        }
        var provider = Vehicles.of(vehicle).orElseThrow();
        Vehicles.Result result = append
            ? provider.appendPoint(vehicle, order.points().getFirst(), order.action() == Vehicles.Action.ATTACK_MOVE)
            : cycle >= 0 ? provider.cycle(vehicle, cycle) : provider.order(vehicle, order);
        if (result.accepted()) {
            var route = provider.status(vehicle).route();
            ownership.trackVehicle(player, vehicle, new Vehicles.Order(order.action(), route.points(),
                route.cycleStart(), order.target(), order.airport()));
        }
        return result;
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
                group.move(route.getFirst());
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

    /** Validate the first pickup before taking over the selected residents' commands. */
    public UnitGroup lootSelection(List<Body> residents, BlockPos first, BlockPos second) {
        return lootSelection(residents, first, second, null);
    }

    public UnitGroup lootSelection(List<Body> residents, BlockPos first, BlockPos second, @Nullable UUID issuer) {
        requireServerThread();
        var people = selection(residents);
        var task = new AreaLoot(this, people.getFirst(), first, second, issuer);
        PointRoute route = task.pickup(people).orElseThrow(() -> new IllegalArgumentException("no accessible loot in area"));
        return apply(people, group -> group.startLoot(route, task));
    }

    /** Each Ctrl click is committed immediately; only the exact actual squad can extend its queue. */
    public boolean appendSelectionPoint(List<Body> residents, WorldPos point, boolean attackMove) {
        requireServerThread();
        List<Body> people = residents.stream().distinct().toList();
        if (people.isEmpty()) {
            throw new IllegalArgumentException("point queues require members");
        }
        people.forEach(this::validate);
        UnitGroup existing = membership.get(people.getFirst().id());
        Set<UUID> selected = people.stream().map(Body::id).collect(Collectors.toSet());
        if (existing != null
            && existing.hasPointQueue()
            && existing.members.equals(selected)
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
        requireServerThread();
        List<Body> people = selection(residents);
        return apply(people, group -> group.startAttack(commands.attack(people, target, commander)));
    }

    /** Stopping always ends the old command, even when no local safe assembly cells exist. */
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
        return apply(people, group -> {});
    }

    private List<Body> selection(List<Body> residents) {
        List<Body> people = residents.stream().distinct().toList();
        if (people.isEmpty()) {
            throw new IllegalArgumentException("squad commands require members");
        }
        people.forEach(this::validate);
        return people;
    }

    private Optional<UnitGroup> exactSelection(List<Body> people) {
        UnitGroup group = membership.get(people.getFirst().id());
        Set<UUID> selected = people.stream().map(Body::id).collect(Collectors.toSet());
        return Optional.ofNullable(group)
            .filter(
            existing ->
                existing.members.equals(selected)
                    && people.stream().allMatch(body -> membership.get(body.id()) == existing));
    }

    /** Transfer membership only once the entire selection has passed command validation. */
    private UnitGroup apply(List<Body> people, Consumer<UnitGroup> action) {
        var existing = exactSelection(people);
        if (existing.isPresent()) {
            action.accept(existing.get());
            return existing.get();
        }
        UnitGroup group = new UnitGroup(this, UUID.randomUUID());
        ofResident(people.getFirst().id()).ifPresent(first -> group.formation = first.formation());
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

    /**
     * The selection rides a vehicle as one squad: an exact existing squad keeps its identity, a partial one becomes a
     * new squad in the formation its first member's squad held. Commands end; membership and the vehicle are kept.
     */
    public UnitGroup embark(List<Body> residents, UUID vehicle) {
        requireServerThread();
        List<Body> people = selection(residents);
        UnitGroup result = apply(people, group -> group.embark(vehicle));
        save();
        return result;
    }

    public void launch(UUID resident, UUID vehicle) {
        ofResident(resident).ifPresent(group -> {
            group.release();
            group.pods.put(resident, vehicle);
            save();
        });
    }

    public void landed(UUID vehicle, WorldPos centre, Vec3 front) {
        for (UnitGroup group : aboard(vehicle)) {
            if (group.pods.values().remove(vehicle)) {
                if (group.pods.isEmpty()) {
                    disembarked(group, centre, front);
                } else {
                    save();
                }
            }
        }
    }

    // A removed pod won't send a landing event. Unloaded passengers may still be flying.
    private void checkPods(UnitGroup group) {
        for (var entry : Map.copyOf(group.pods).entrySet()) {
            loaded(entry.getKey()).ifPresent(body -> {
                Entity ride = body.mob().getVehicle();
                if (ride == null || !ride.getUUID().equals(entry.getValue()) || ride.isRemoved()) {
                    landed(entry.getValue(), WorldSpaces.at(body.mob()), body.mob().getLookAngle());
                }
            });
        }
    }

    public List<UnitGroup> aboard(UUID vehicle) {
        requireServerThread();
        return groups.values().stream().filter(group -> group.vehicles().contains(vehicle)).toList();
    }

    /** The squad is on its feet again: it holds a line around the centre in its kept formation, or waits if it can't. */
    public void disembarked(UnitGroup group, WorldPos centre, Vec3 front) {
        requireGroup(group);
        Deployment.Formation formation = group.formation();
        group.aboard = null;

        Vec3 facing = new Vec3(front.x, 0, front.z);
        facing = facing.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : facing.normalize();
        double half = Math.max(1, group.members.size() - 1) * formation.spacing() / 2;
        Vec3 sideways = new Vec3(-facing.z, 0, facing.x).scale(half);
        Vec3 mid = Vec3.atBottomCenterOf(centre.cell());
        try {
            group.hold(new Deployment(centre.at(BlockPos.containing(mid.subtract(sideways))),
                centre.at(BlockPos.containing(mid.add(sideways))), facing, formation));
        } catch (IllegalArgumentException | IllegalStateException crowded) {
            group.stop(group.members.stream().map(this::loaded).flatMap(Optional::stream).toList());
        }
        save();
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
        group.memberAdded();
        save();
    }

    void remove(UnitGroup group, UUID resident) {
        requireGroup(group);
        boolean lastPod = group.pods.containsKey(resident) && group.pods.size() == 1;
        group.removeMember(resident);
        membership.remove(resident, group);
        if (group.members.isEmpty()) {
            groups.remove(group.id());
        } else if (lastPod) {
            group.members.stream().map(this::loaded).flatMap(Optional::stream).findFirst().ifPresent(body ->
                disembarked(group, WorldSpaces.at(body.mob()), body.mob().getLookAngle()));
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
                group.tick();
            }
        }
    }

    void clear() {
        groups.values().forEach(UnitGroup::release);
        groups.clear();
        membership.clear();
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
