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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
                        group.formation = formation(saved).orElse(null);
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
        UnitGroup group = new UnitGroup(this, UUID.randomUUID());
        people.forEach(body -> group.members.add(body.id()));
        group.validateSelection(people, route);
        groups.put(group.id(), group);
        try {
            if (patrol) {
                group.patrol(route);
            } else {
                group.move(route.getFirst());
            }
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            groups.remove(group.id(), group);
            throw rejected;
        }
        // New handles already own only the selected residents. Closing an old handle cannot
        // cancel its replacement, and the old group's unselected members keep their handles.
        for (Body body : people) {
            UnitGroup previous = membership.put(body.id(), group);
            if (previous != null) {
                previous.removeMember(body.id());
                if (previous.members.isEmpty()) {
                    groups.remove(previous.id(), previous);
                }
            }
        }
        save();
        return group;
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
        UnitGroup group = exactSelection(people).orElseThrow(() -> new IllegalArgumentException("select one squad"));
        var task = new AreaLoot(this, people.getFirst(), first, second, issuer);
        PointRoute route = task.pickup(people).orElseThrow(() -> new IllegalArgumentException("no accessible loot in area"));
        group.startPoints(route);
        group.loot = task;
        return group;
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
        UnitGroup group = exactSelection(people).orElseGet(() -> detachedSelection(people));
        boolean fresh = !groups.containsKey(group.id());
        // ResidentCommands validates the complete target batch before replacing any old handle.
        List<ResidentCommands.Order> attacks = commands.attack(people, target, commander);
        if (fresh) {
            groups.put(group.id(), group);
        }
        group.startAttack(attacks);
        transfer(people, group);
        return group;
    }

    /** Stopping always ends the old command, even when no local safe assembly cells exist. */
    public UnitGroup stopSelection(List<Body> residents) {
        requireServerThread();
        List<Body> people = selection(residents);
        UnitGroup group = exactSelection(people).orElseGet(() -> detachedSelection(people));
        groups.putIfAbsent(group.id(), group);
        group.stop(people);
        transfer(people, group);
        return group;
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

    private UnitGroup detachedSelection(List<Body> people) {
        UnitGroup group = new UnitGroup(this, UUID.randomUUID());
        people.forEach(body -> group.members.add(body.id()));
        return group;
    }

    private void transfer(List<Body> people, UnitGroup group) {
        for (Body body : people) {
            UnitGroup previous = membership.put(body.id(), group);
            if (previous != null && previous != group) {
                previous.removeMember(body.id());
                if (previous.members.isEmpty()) {
                    groups.remove(previous.id(), previous);
                }
            }
        }
        save();
    }

    private boolean startSelectionPoints(List<Body> people, PointRoute route) {
        UnitGroup group = new UnitGroup(this, UUID.randomUUID());
        people.forEach(body -> group.members.add(body.id()));
        groups.put(group.id(), group);
        try {
            group.startPoints(route);
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            groups.remove(group.id(), group);
            throw rejected;
        }
        for (Body body : people) {
            UnitGroup previous = membership.put(body.id(), group);
            if (previous != null) {
                previous.removeMember(body.id());
                if (previous.members.isEmpty()) {
                    groups.remove(previous.id(), previous);
                }
            }
        }
        save();
        return true;
    }

    /**
     * The selection rides a vehicle as one squad: an exact existing squad keeps its identity, a partial one becomes a
     * new squad in the formation its first member's squad held. Commands end; membership and the vehicle are kept.
     */
    public UnitGroup embark(List<Body> residents, UUID vehicle) {
        requireServerThread();
        List<Body> people = selection(residents);
        Deployment.Formation formation = Optional.ofNullable(membership.get(people.getFirst().id()))
            .map(UnitGroup::formation).orElseGet(() -> new Deployment.Formation(2));
        UnitGroup group = exactSelection(people).orElseGet(() -> detachedSelection(people));
        groups.putIfAbsent(group.id(), group);
        group.embark(vehicle);
        group.formation = formation;
        transfer(people, group);
        return group;
    }

    public List<UnitGroup> aboard(UUID vehicle) {
        requireServerThread();
        return groups.values().stream().filter(group -> vehicle.equals(group.aboard)).toList();
    }

    /** The squad is on its feet again: it holds a line around the centre in its kept formation, or waits if it can't. */
    public void disembarked(UnitGroup group, WorldPos centre, Vec3 front) {
        requireGroup(group);
        Deployment.Formation formation = group.formation();
        group.aboard = null;
        group.formation = null;
        Vec3 facing = new Vec3(front.x, 0, front.z);
        facing = facing.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : facing.normalize();
        double half = Math.max(1, group.members.size() - 1) * formation.spacing() / 2;
        Vec3 sideways = new Vec3(-facing.z, 0, facing.x).scale(half);
        Vec3 mid = Vec3.atBottomCenterOf(centre.cell());
        try {
            group.hold(new Deployment(centre.at(BlockPos.containing(mid.subtract(sideways))),
                centre.at(BlockPos.containing(mid.add(sideways))), facing, formation));
        } catch (IllegalArgumentException | IllegalStateException crowded) {
            group.release();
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
        group.changed = true;
        save();
    }

    void remove(UnitGroup group, UUID resident) {
        requireGroup(group);
        group.removeMember(resident);
        membership.remove(resident, group);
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
            group.tick();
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
                if (group.aboard != null && group.formation != null) {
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
