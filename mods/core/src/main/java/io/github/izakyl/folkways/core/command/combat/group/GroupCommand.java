package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.support.WorkStances;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

import io.github.izakyl.folkways.core.command.combat.group.UnitGroup.CommandKind;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup.EndReason;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup.Phase;

/** One execution, including all legs and member handles. Never persisted. */
final class GroupCommand {
    private static final int DWELL = 20;
    private static final int TRAVEL_BUDGET = 2400;
    private static final int STALL_TICKS = 100;

    private final UnitGroups owner;
    private final UnitGroup group;
    private final Map<UUID, ResidentCommands.Order> orders = new LinkedHashMap<>();
    private final Map<UUID, MemberProgress> progress = new LinkedHashMap<>();
    final Set<UUID> failedMembers = new LinkedHashSet<>();
    private UUID commandId;
    private CommandKind commandKind = CommandKind.NONE;
    EndReason endReason = EndReason.NONE;
    private List<Deployment> deployments = List.of();
    private ResidentCommands.Mode mode;
    private PointRoute points;
    private AreaLoot loot;
    private boolean assignLoot;
    private boolean looted;

    /** Only the authored intent is shared. Every resident owns its cursor, dwell and recovery budget. */
    private static final class MemberProgress {
        int stop;
        int dwell;
        int travelling;
        int stalled;
        int retries;
        double closest = Double.MAX_VALUE;
        WorldPos goal;
        boolean parked;

        void start(WorldPos destination) {
            goal = destination;
            dwell = 0;
            travelling = 0;
            retries = 0;
            resetDistance();
        }

        void resetDistance() {
            stalled = 0;
            closest = Double.MAX_VALUE;
        }

        boolean stalled(Body body, WorldPos destination) {
            double distance = WorldSpaces.world(body.mob().level(), destination)
                .map(at -> at.distanceTo(body.mob().position())).orElse(Double.MAX_VALUE);
            if (distance < closest - .5) {
                closest = distance;
                stalled = 0;
            }
            return ++stalled >= STALL_TICKS;
        }
    }

    GroupCommand(UnitGroup group, UnitGroups owner) {
        this.group = group;
        this.owner = owner;
    }

    private void begin(CommandKind kind, UUID generation) {
        commandKind = kind;
        commandId = generation;
    }

    Phase phase() {
        if (commandId == null) return Phase.IDLE;
        if (orders.isEmpty()) return Phase.WAITING;
        if (orders.values().stream().anyMatch(order -> order.mode() == ResidentCommands.Mode.ATTACK || order.engaged())) {
            return Phase.ENGAGING;
        }
        if (orders.values().stream().anyMatch(ResidentCommands.Order::yieldingToDanger)) {
            return Phase.EVADING;
        }
        return orders.entrySet().stream().allMatch(entry ->
            owner.loaded(entry.getKey()).filter(body -> holding(body, entry.getValue())).isPresent())
            ? Phase.HOLDING : Phase.LINE;
    }

    private static boolean holding(Body body, ResidentCommands.Order order) {
        return order != null && order.boundTo(body) && order.status() == ResidentCommands.Status.HOLDING
            && WorkStances.standingIn(body.mob(), Stances.at(order.destination()));
    }

    List<Deployment> patrolRoute() {
        return deployments.size() > 1 ? deployments : List.of();
    }

    /** The card has one cursor. It describes the first active member, never gates another member. */
    int patrolStop() {
        if (points == null && deployments.size() < 2) return -1;
        return progress.entrySet().stream().filter(entry -> orders.containsKey(entry.getKey()) && !entry.getValue().parked)
            .mapToInt(entry -> entry.getValue().stop).findFirst().orElse(0);
    }

    List<WorldPos> pointRoute() {
        if (points != null) return points.points;
        if (loot == null) return List.of();
        return progress.entrySet().stream().filter(entry -> loot.assigned(entry.getKey()))
            .map(entry -> entry.getValue().goal).limit(1).toList();
    }

    boolean routeComplete() {
        if (looted || endReason == EndReason.PACKS_FULL) return true;
        if (points == null || points.loops()) return false;
        return group.groundMembers().stream().allMatch(id -> {
            var member = progress.get(id);
            return failedMembers.contains(id) || member != null && (member.parked
                || member.stop == points.points.size() - 1 && member.dwell > DWELL);
        });
    }

    Optional<UUID> pointCommandId() {
        return points == null ? Optional.empty() : Optional.of(points.commandId);
    }

    Optional<UUID> commandId() {
        return Optional.ofNullable(commandId);
    }

    CommandKind commandKind() {
        return commandKind;
    }

    EndReason endReason() {
        return endReason;
    }

    Set<UUID> failedMembers() {
        return Set.copyOf(failedMembers);
    }

    int waitingMembers() {
        if (commandId == null) return failedMembers.size();
        int waiting = 0;
        for (var id : group.groundMembers()) {
            var order = orders.get(id);
            if (order == null || order.engaged() || order.yieldingToDanger()
                || owner.loaded(id).filter(body -> holding(body, order)).isEmpty()) waiting++;
        }
        return waiting;
    }

    boolean attackMove() {
        return loot != null || points != null && points.attackMove;
    }

    int cycleStart() {
        return points == null ? -1 : points.cycleStart;
    }

    boolean pointQueueOpen() {
        return points != null && points.appendable && !points.loops();
    }

    Optional<WorldPos> captain() {
        return points == null ? Optional.empty() : Optional.of(points.points.get(patrolStop()));
    }

    Set<UUID> missing() {
        owner.requireGroup(group);
        var missing = new LinkedHashSet<>(group.groundMembers());
        missing.removeIf(id -> owner.loaded(id).isPresent());
        return Set.copyOf(missing);
    }

    Map<UUID, WorldPos> destinations() {
        Map<UUID, WorldPos> destinations = new LinkedHashMap<>();
        orders.forEach((member, order) -> destinations.put(member, order.destination()));
        return Map.copyOf(destinations);
    }

    void move(Deployment intent) {
        deploy(List.of(intent), ResidentCommands.Mode.HOLD);
    }

    void hold(Deployment intent) {
        move(intent);
    }

    void guard(Deployment intent) {
        deploy(List.of(intent), ResidentCommands.Mode.GUARD);
    }

    void retreat(Deployment intent) {
        deploy(List.of(intent), ResidentCommands.Mode.RETREAT);
    }

    void patrol(List<Deployment> route) {
        if (route.size() < 2 || route.size() > 16) {
            throw new IllegalArgumentException("a patrol needs two to sixteen stops");
        }
        deploy(List.copyOf(route), ResidentCommands.Mode.GUARD);
    }

    private void deploy(List<Deployment> route, ResidentCommands.Mode mode) {
        var bodies = loaded();
        for (var stop : route) {
            if (!route.getFirst().left().sameRealm(stop.left())) {
                throw new IllegalArgumentException("patrol stops must be in the same realm");
            }
            if (!bodies.isEmpty()) validate(bodies, stop.line(bodies.size()));
        }
        deployments = route;
        this.mode = mode;
        begin(CommandKind.DEPLOYMENT, UUID.randomUUID());
        startMovement(bodies);
    }

    void gather(WorldPos center, Vec3 front) {
        owner.requireGroup(group);
        Vec3 facing = new Vec3(front.x, 0, front.z).normalize();
        double half = Math.max(1, group.members.size());
        Vec3 sideways = new Vec3(-facing.z, 0, facing.x).scale(half);
        Vec3 mid = Vec3.atBottomCenterOf(center.cell());
        move(
            new Deployment(
            center.at(BlockPos.containing(mid.subtract(sideways))),
            center.at(BlockPos.containing(mid.add(sideways))),
            facing,
            new Deployment.Formation(2)));
    }

    void startPoints(PointRoute route) {
        points = route;
        mode = route.attackMove ? ResidentCommands.Mode.GUARD : ResidentCommands.Mode.HOLD;
        begin(route.attackMove ? CommandKind.ATTACK_MOVE : CommandKind.DIRECT, route.commandId);
        startMovement(loaded());
    }

    private void startMovement(List<Body> bodies) {
        var targets = new ArrayList<ResidentCommands.Target>();
        for (Body body : bodies) {
            var member = new MemberProgress();
            progress.put(body.id(), member);
            targets.add(nextStop(body, member));
        }
        install(targets);
    }

    private ResidentCommands.Target nextStop(Body body, MemberProgress member) {
        if (points != null) {
            member.start(points.destination(body, member.stop));
        } else {
            var stop = deployments.get(member.stop);
            var members = List.copyOf(group.groundMembers());
            member.start(stop.line(members.size()).get(members.indexOf(body.id())));
        }
        return travel(body, member);
    }

    private ResidentCommands.Target travel(Body body, MemberProgress member) {
        var goal = member.goal;
        var leg = PointRoute.leg(body, goal, member.retries > 0);
        if (deployments.isEmpty() || mode == ResidentCommands.Mode.RETREAT) {
            return new ResidentCommands.Target(body, leg, mode, Optional.empty());
        }
        var deployment = deployments.get(member.stop);
        var level = (ServerLevel) body.mob().level();
        var point = deployment.left();
        Vec3 from = WorldSpaces.world(level, point).orElseThrow();
        var offset = BlockPos.containing(Vec3.atLowerCornerOf(point.cell()).add(deployment.front().scale(10)));
        Vec3 front = WorldSpaces.world(level, point.at(offset)).orElseThrow().subtract(from).normalize();
        return new ResidentCommands.Target(body, leg, mode, Optional.of(front));
    }

    private void install(List<ResidentCommands.Target> targets) {
        for (var order : owner.commands.replace(targets)) {
            if (order.guarding() && (points != null || loot != null)) order.deliberateGuard();
            if (order.mode() == ResidentCommands.Mode.HOLD) order.allowDangerRetreat();
            orders.put(order.resident(), order);
        }
    }

    boolean hasPointQueue() {
        return points != null && (points.appendable || points.points.size() == 1);
    }

    void appendPoint(List<Body> bodies, WorldPos point) {
        if (!hasPointQueue() || bodies.size() != group.groundMembers().size()) {
            throw new IllegalArgumentException("point queue no longer owns the complete selection");
        }
        // A member that exhausted its travel budget cannot veto the others' next waypoint.
        var active = new ArrayList<Body>();
        for (var body : bodies) {
            var order = orders.get(body.id());
            var current = owner.commands.current(body.id()).orElse(null);
            if (failedMembers.contains(body.id()) && current == null) continue;
            if (order == null || !order.boundTo(body) || current != order) {
                throw new IllegalArgumentException("point order replaced");
            }
            active.add(body);
        }
        points.append(active, point);
    }

    void startAttack(List<ResidentCommands.Order> attacks) {
        begin(CommandKind.ATTACK, UUID.randomUUID());
        for (var order : attacks) {
            orders.put(order.resident(), order.allowDangerRetreat());
            progress.put(order.resident(), new MemberProgress());
        }
    }

    private void tickAttack(Body body, MemberProgress member, ResidentCommands.Order order) {
        var result = order.attackEnd();
        if (result == ResidentCommands.AttackEnd.NONE) {
            if (order.status() == ResidentCommands.Status.FAILED) result = ResidentCommands.AttackEnd.FAILED;
            else if (++member.travelling >= 600) result = ResidentCommands.AttackEnd.TIMED_OUT;
            else return;
        }
        if (result == ResidentCommands.AttackEnd.FAILED) failedMembers.add(body.id());
        if (!failedMembers.isEmpty()) {
            endReason = failedMembers.containsAll(group.members) ? EndReason.FAILED : EndReason.PARTIAL_FAILURE;
        } else if (endReason == EndReason.NONE || endReason == EndReason.TARGET_DEFEATED) {
            endReason = EndReason.valueOf(result.name());
        }
        park(body, member);
    }

    void stop(List<Body> bodies) {
        begin(CommandKind.STOP, UUID.randomUUID());
        endReason = EndReason.STOPPED;
        for (Body body : bodies) holdHere(body);
        if (orders.isEmpty()) {
            commandId = null;
            commandKind = CommandKind.NONE;
            endReason = EndReason.NO_SAFE_ANCHOR;
        }
    }

    void holdHere(Body body) {
        if (commandId == null) begin(CommandKind.STOP, UUID.randomUUID());
        var member = new MemberProgress();
        progress.put(body.id(), member);
        park(body, member);
    }

    private void park(Body body, MemberProgress member) {
        member.parked = true;
        var here = WorldSpaces.at(body.mob());
        if (!Footing.withFeetAt(body.mob().level(), here.block(body.mob().level()))) {
            member.goal = null;
            release(body.id());
            return;
        }
        member.start(here);
        install(List.of(hold(body)));
    }

    private ResidentCommands.Target hold(Body body) {
        return new ResidentCommands.Target(body, WorldSpaces.at(body.mob()), ResidentCommands.Mode.HOLD, Optional.empty());
    }

    void startLoot(AreaLoot task, List<Body> bodies) {
        loot = task;
        mode = ResidentCommands.Mode.GUARD;
        begin(CommandKind.ATTACK_MOVE, UUID.randomUUID());
        var targets = new ArrayList<ResidentCommands.Target>();
        for (Body body : bodies) {
            var member = new MemberProgress();
            progress.put(body.id(), member);
            var pickup = loot.pickup(body);
            if (pickup.isPresent()) {
                member.start(pickup.get());
                targets.add(travel(body, member));
            } else {
                targets.add(hold(body));
            }
        }
        if (!loot.busy()) throw new IllegalArgumentException("no accessible loot in area");
        install(targets);
    }

    private void release(UUID id) {
        var previous = orders.remove(id);
        if (previous != null) previous.close();
        if (loot != null && loot.assigned(id)) {
            loot.release(id);
            assignLoot = true;
        }
    }

    void suspend(UUID id) {
        release(id);
        progress.remove(id);
    }

    void removeMember(UUID id) {
        suspend(id);
        failedMembers.remove(id);
        if (points != null) points.remove(id);
    }

    void close() {
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
    }

    private List<Body> loaded() {
        return group.groundMembers().stream().map(owner::loaded).flatMap(Optional::stream).toList();
    }

    void tick() {
        if (commandId == null) return;
        List<Body> available = new ArrayList<>();
        for (UUID id : List.copyOf(group.members)) {
            if (group.pods.containsKey(id)) continue;
            var body = owner.loaded(id).orElse(null);
            var order = orders.get(id);
            if (body == null) {
                release(id);
                continue;
            }
            if (Vehicles.carried(body)) {
                if (loot != null) release(id);
                continue;
            }
            var current = owner.commands.current(id).orElse(null);
            if (current != null && current != order && progress.containsKey(id)) {
                owner.remove(group, id);
                continue;
            }
            if (order != null && !order.boundTo(body)) {
                release(id);
                order = null;
            }
            if (order != null && order.status() == ResidentCommands.Status.RELEASED
                && order.mode() != ResidentCommands.Mode.ATTACK) {
                owner.remove(group, id);
                continue;
            }
            available.add(body);
            var member = progress.computeIfAbsent(id, ignored -> new MemberProgress());
            try {
                if (order == null) {
                    if (failedMembers.contains(id)) continue;
                    if (member.parked) {
                        if (member.goal != null) park(body, member);
                    } else if (loot != null) {
                        assignLoot = true;
                    } else if (points != null || !deployments.isEmpty()) {
                        install(List.of(nextStop(body, member)));
                    } else {
                        park(body, member);
                    }
                } else if (order.mode() == ResidentCommands.Mode.ATTACK) {
                    tickAttack(body, member, order);
                } else if (!member.parked && (loot == null || loot.assigned(id))) {
                    tickTravel(body, member, order);
                }
            } catch (IllegalArgumentException unavailable) {
                blocked(body, EndReason.ROUTE_NO_PATH);
            }
        }
        if (loot != null && assignLoot && !available.isEmpty()) dispatch(available);
        if (orders.isEmpty() && !failedMembers.isEmpty() && failedMembers.containsAll(group.groundMembers())) {
            group.endCommand(endReason);
        }
    }

    private void tickTravel(Body body, MemberProgress member, ResidentCommands.Order order) {
        if (order.engaged() || order.yieldingToDanger()) {
            member.dwell = 0;
            member.resetDistance();
            return;
        }
        boolean arrived = holding(body, order);
        if (loot != null && loot.withinReach(body)) {
            if (++member.dwell > DWELL) {
                loot.arrived(body);
                assignLoot = true;
            }
            return;
        }
        if (arrived && order.destination().equals(member.goal)) {
            if (loot != null) {
                blocked(body, EndReason.ROUTE_MEMBER_BLOCKED);
            } else if (member.dwell <= DWELL) {
                member.dwell++;
            }
            if (member.dwell > DWELL && loot == null) advance(body, member);
            return;
        }
        member.dwell = 0;
        if (++member.travelling >= TRAVEL_BUDGET) {
            blocked(body, EndReason.ROUTE_TIMED_OUT);
        } else if (arrived) {
            member.resetDistance();
            install(List.of(travel(body, member)));
        } else if (order.status() == ResidentCommands.Status.FAILED || member.stalled(body, order.destination())) {
            if (loot != null || member.retries >= 2) {
                blocked(body, EndReason.ROUTE_MEMBER_BLOCKED);
                return;
            }
            member.retries++;
            member.resetDistance();
            if (points != null) {
                member.goal = points.alternative(body, member.stop, member.goal).orElse(member.goal);
            }
            install(List.of(travel(body, member)));
        }
    }

    private void advance(Body body, MemberProgress member) {
        if (points != null) {
            if (member.stop + 1 < points.points.size()) member.stop++;
            else if (points.loops()) member.stop = points.cycleStart;
            else return;
        } else if (deployments.size() > 1) {
            member.stop = (member.stop + 1) % deployments.size();
        } else {
            return;
        }
        install(List.of(nextStop(body, member)));
    }

    private void blocked(Body body, EndReason reason) {
        if (loot != null) {
            loot.skip(body);
            assignLoot = true;
            return;
        }
        release(body.id());
        failedMembers.add(body.id());
        endReason = points == null ? EndReason.FAILED : reason;
        if (!failedMembers.containsAll(group.groundMembers())) endReason = EndReason.PARTIAL_FAILURE;
    }

    /** Rescan only when work was released. Idle members have first claim on a failed approach. */
    private void dispatch(List<Body> bodies) {
        assignLoot = false;
        var idle = bodies.stream().filter(body -> !loot.assigned(body.id()) && !progress.get(body.id()).parked)
            .sorted(Comparator.comparing(body -> progress.get(body.id()).goal != null)).toList();
        for (Body body : idle) {
            var member = progress.get(body.id());
            var pickup = loot.pickup(body);
            if (pickup.isPresent()) {
                member.start(pickup.get());
                try {
                    install(List.of(travel(body, member)));
                } catch (IllegalArgumentException unavailable) {
                    blocked(body, EndReason.ROUTE_NO_PATH);
                }
            } else if (member.goal != null || !orders.containsKey(body.id())) {
                member.goal = null;
                install(List.of(hold(body)));
            }
        }
        if (!assignLoot && !loot.busy()) {
            boolean full = loot.full(bodies);
            loot = null;
            looted = true;
            progress.values().forEach(member -> member.parked = true);
            if (full) group.endCommand(EndReason.PACKS_FULL);
        }
    }

    private void validate(List<Body> bodies, List<WorldPos> cells) {
        for (int n = 0; n < bodies.size(); n++) {
            Body body = bodies.get(n);
            WorldPos cell = cells.get(n);
            owner.commands.validate(body, cell);
            if (!Footing.withFeetAt(body.mob().level(), cell.block(body.mob().level()))) {
                throw new IllegalArgumentException("a formation slot has no standing room");
            }
        }
    }

    void validateSelection(List<Body> bodies, List<Deployment> route) {
        for (Deployment stop : route) {
            List<WorldPos> cells = stop.line(bodies.size());
            validate(bodies, cells);
            for (int n = 0; n < bodies.size(); n++) {
                Body body = bodies.get(n);
                var level = body.mob().level();
                var feet = cells.get(n).block(level);
                if (!level.hasChunksAt(feet.offset(-1, -1, -1), feet.offset(1, 2, 1))
                    || !level.getFluidState(feet).isEmpty()
                    || !level.getFluidState(feet.above()).isEmpty()
                    || WalkNodeEvaluator.getPathTypeStatic(
                    new PathfindingContext(level, body.mob()), feet.mutable())
                    != PathType.WALKABLE) {
                    throw new IllegalArgumentException("a selection formation slot is unsafe");
                }
            }
        }
    }
}
