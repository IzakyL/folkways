package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.GroupRoute;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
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
    // Following looks at its anchor this often, and moves the squad only once the anchor has gone this far.
    private static final int FOLLOW_TICKS = 10;
    private static final double FOLLOW_SHIFT = 3;
    // Beyond these distances from their places followers run, travel in legs, and leave a fight behind.
    private static final double HURRY = 12;
    private static final double FAR = 24;
    private static final double ABANDON_FIGHT = 32;
    private static final int LEG_TICKS = 40;
    private static final int RETRY_TICKS = 100;

    private final UnitGroups owner;
    private final UnitGroup group;
    private final Map<UUID, ResidentCommands.Order> orders = new LinkedHashMap<>();
    private final Map<UUID, MemberProgress> progress = new LinkedHashMap<>();
    final Set<UUID> failedMembers = new LinkedHashSet<>();
    private UUID commandId;
    // Where the command was given. Members in another dimension hold there instead of taking part.
    private ResourceKey<Level> dimension;
    private CommandKind commandKind = CommandKind.NONE;
    EndReason endReason = EndReason.NONE;
    private List<Deployment> deployments = List.of();
    private ResidentCommands.Mode mode;
    private PointRoute points;
    private AreaLoot loot;
    private SquadAnchor anchor;
    private WorldPos anchorGround;
    private Set<WorldPos> anchorPlaces = Set.of();
    private boolean anchorLost;
    private long nextFollow;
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
        long issued;
        long retryAt;
        WorldPos avoided;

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

        boolean stalled(Body body, WorldPos destination, int ticks) {
            double distance = WorldSpaces.world(body.mob().level(), destination)
                .map(at -> at.distanceTo(body.mob().position())).orElse(Double.MAX_VALUE);
            if (distance < closest - .5) {
                closest = distance;
                stalled = 0;
            }
            stalled += ticks;
            return stalled >= STALL_TICKS;
        }
    }

    GroupCommand(UnitGroup group, UnitGroups owner) {
        this.group = group;
        this.owner = owner;
    }

    private void begin(CommandKind kind, UUID generation, List<Body> bodies) {
        commandKind = kind;
        commandId = generation;
        dimension = bodies.isEmpty() ? null : bodies.getFirst().mob().level().dimension();
    }

    Phase phase() {
        if (commandId == null) return Phase.IDLE;
        if (anchorLost || orders.keySet().stream().noneMatch(id -> owner.loaded(id).isPresent())) return Phase.WAITING;
        if (orders.values().stream().anyMatch(order -> order.mode() == ResidentCommands.Mode.ATTACK || order.engaged())) {
            return Phase.ENGAGING;
        }
        if (orders.values().stream().anyMatch(ResidentCommands.Order::yieldingToDanger)) {
            return Phase.EVADING;
        }
        return orders.entrySet().stream().allMatch(entry ->
            owner.loaded(entry.getKey()).map(body -> holding(body, entry.getValue())).orElse(true))
            ? Phase.HOLDING : Phase.LINE;
    }

    private static boolean holding(Body body, ResidentCommands.Order order) {
        return order != null && order.status() == ResidentCommands.Status.HOLDING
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
        orders.forEach((member, order) -> {
            if (owner.loaded(member).isPresent()) destinations.put(member, order.destination());
        });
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

    void patrol(List<Deployment> route) {
        if (route.size() < 2 || route.size() > 16) {
            throw new IllegalArgumentException("a patrol needs two to sixteen stops");
        }
        deploy(List.copyOf(route), ResidentCommands.Mode.GUARD);
    }

    private void deploy(List<Deployment> route, ResidentCommands.Mode mode) {
        var bodies = loaded(route.getFirst().left());
        for (var stop : route) {
            if (!route.getFirst().left().sameRealm(stop.left())) {
                throw new IllegalArgumentException("patrol stops must be in the same realm");
            }
            if (!bodies.isEmpty()) validate(bodies, stop.line(bodies.size()));
        }
        deployments = route;
        this.mode = mode;
        begin(CommandKind.DEPLOYMENT, UUID.randomUUID(), bodies);
        startMovement(bodies);
    }

    void startPoints(PointRoute route) {
        points = route;
        mode = route.attackMove ? ResidentCommands.Mode.GUARD : ResidentCommands.Mode.HOLD;
        var bodies = loaded(route.points.getFirst());
        begin(route.attackMove ? CommandKind.ATTACK_MOVE : CommandKind.DIRECT, route.commandId, bodies);
        startMovement(bodies);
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
            var members = List.copyOf(group.groundMembers(body.mob().level()));
            member.start(stop.line(members.size()).get(members.indexOf(body.id())));
        }
        return travel(body, member);
    }

    private ResidentCommands.Target travel(Body body, MemberProgress member) {
        var goal = member.goal;
        var leg = PointRoute.leg(body, goal, member.retries > 0);
        if (deployments.isEmpty()) {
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
            if (order.guarding() && (points != null || loot != null || anchor != null)) order.deliberateGuard();
            if (order.mode() == ResidentCommands.Mode.HOLD) order.allowDangerRetreat();
            orders.put(order.resident(), order);
        }
    }

    boolean hasPointQueue() {
        return points != null && (points.appendable || points.points.size() == 1);
    }

    void appendPoint(List<Body> bodies, WorldPos point) {
        if (!hasPointQueue() || bodies.size() != group.groundMembers(bodies.getFirst().mob().level()).size()) {
            throw new IllegalArgumentException("point queue no longer owns the complete selection");
        }
        // A member that exhausted its travel budget cannot veto the others' next waypoint.
        var active = new ArrayList<Body>();
        for (var body : bodies) {
            var order = orders.get(body.id());
            var current = owner.commands.current(body.id()).orElse(null);
            if (failedMembers.contains(body.id()) && current == null) continue;
            if (order == null || current != order) {
                throw new IllegalArgumentException("point order replaced");
            }
            active.add(body);
        }
        points.append(active, point);
    }

    void startAttack(List<Body> bodies, List<ResidentCommands.Order> attacks) {
        begin(CommandKind.ATTACK, UUID.randomUUID(), bodies);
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
        begin(CommandKind.STOP, UUID.randomUUID(), bodies);
        endReason = EndReason.STOPPED;
        for (Body body : bodies) arrived(body, null);
        if (orders.isEmpty()) {
            commandId = null;
            commandKind = CommandKind.NONE;
            endReason = EndReason.NO_SAFE_ANCHOR;
        }
    }

    /** A member set down here, wherever its order pointed: it holds, near the landing if one was named. */
    void arrived(Body body, @Nullable WorldPos landing) {
        if (commandId == null) begin(CommandKind.STOP, UUID.randomUUID(), List.of(body));
        var member = new MemberProgress();
        progress.put(body.id(), member);
        var slot = landing == null ? Optional.<WorldPos>empty() : landing(body, landing);
        if (slot.isPresent()) {
            try {
                member.parked = true;
                member.start(slot.get());
                install(List.of(hold(body, slot.get())));
                return;
            } catch (IllegalArgumentException unavailable) {
                // It holds where it stands instead.
            }
        }
        park(body, member);
    }

    /** Free ground by the landing that no other member has taken, or none for a member already there. */
    private Optional<WorldPos> landing(Body body, WorldPos landing) {
        var here = WorldSpaces.at(body.mob());
        int radius = Math.max(3, (int) Math.ceil(Math.sqrt(group.members.size())));
        if (!landing.sameRealm(here) || landing.cell().closerThan(here.cell(), radius + .5)) return Optional.empty();
        var taken = progress.values().stream().map(member -> member.goal).filter(Objects::nonNull).toList();
        return GroupRoute.connected(body, landing, radius).stream()
            .filter(at -> !taken.contains(at) && GroupRoute.safe(body, at))
            .min(Comparator.comparingDouble(at -> at.cell().distSqr(landing.cell())));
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
        install(List.of(hold(body, here)));
    }

    private ResidentCommands.Target hold(Body body, WorldPos at) {
        return new ResidentCommands.Target(body, at, ResidentCommands.Mode.HOLD, Optional.empty());
    }

    void startLoot(AreaLoot task, List<Body> bodies) {
        loot = task;
        mode = ResidentCommands.Mode.GUARD;
        begin(CommandKind.ATTACK_MOVE, UUID.randomUUID(), bodies);
        var targets = new ArrayList<ResidentCommands.Target>();
        for (Body body : bodies) {
            var member = new MemberProgress();
            progress.put(body.id(), member);
            var pickup = loot.pickup(body);
            if (pickup.isPresent()) {
                member.start(pickup.get());
                targets.add(travel(body, member));
            } else {
                targets.add(hold(body, WorldSpaces.at(body.mob())));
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

    /** The members a command to this place reaches; those in another dimension hold where they are. */
    private List<Body> loaded(WorldPos destination) {
        var bodies = group.groundMembers().stream().map(owner::loaded).flatMap(Optional::stream).toList();
        var near = bodies.stream().filter(body -> destination.in(body.mob().level())).toList();
        return near.isEmpty() ? bodies : near;
    }

    void tick() {
        if (commandId == null) return;
        List<Body> available = new ArrayList<>();
        for (UUID id : List.copyOf(group.members)) {
            if (group.pods.containsKey(id)) continue;
            var body = owner.loaded(id).orElse(null);
            var order = orders.get(id);
            if (body == null) {
                // Orders wait for the resident to load again; loot goes to somebody who is here.
                if (loot != null) release(id);
                continue;
            }
            if (Vehicles.carried(body)) {
                if (loot != null) release(id);
                continue;
            }
            if (owner.inTransit(body)) {
                release(id);
                continue;
            }
            if (elsewhere(id, body)) {
                arrived(body, null);
                continue;
            }
            var current = owner.commands.current(id).orElse(null);
            if (current != null && current != order && progress.containsKey(id)) {
                owner.remove(group, id);
                continue;
            }
            if (order != null && order.status() == ResidentCommands.Status.RELEASED
                && order.mode() != ResidentCommands.Mode.ATTACK) {
                owner.remove(group, id);
                continue;
            }
            available.add(body);
            var member = progress.computeIfAbsent(id, ignored -> new MemberProgress());
            if (anchor != null) continue;
            try {
                if (order == null) {
                    if (failedMembers.contains(id)) continue;
                    if (member.parked) {
                        park(body, member);
                    } else if (loot != null) {
                        assignLoot = true;
                    } else if (points != null || !deployments.isEmpty()) {
                        install(List.of(nextStop(body, member)));
                    } else {
                        park(body, member);
                    }
                } else if (order.mode() == ResidentCommands.Mode.ATTACK) {
                    tickAttack(body, member, order);
                } else if (member.parked && order.status() == ResidentCommands.Status.FAILED) {
                    park(body, member);
                } else if (!member.parked && (loot == null || loot.assigned(id))) {
                    tickTravel(body, member, order);
                }
            } catch (IllegalArgumentException unavailable) {
                blocked(body, EndReason.ROUTE_NO_PATH);
            }
        }
        if (anchor != null) {
            tickFollow(available);
            return;
        }
        if (loot != null && assignLoot && !available.isEmpty()) dispatch(available);
        if (orders.isEmpty() && !failedMembers.isEmpty() && failedMembers.containsAll(group.groundMembers())) {
            group.endCommand(endReason);
        }
    }

    void startFollow(SquadAnchor follow, List<Body> bodies) {
        begin(CommandKind.FOLLOW, UUID.randomUUID(), List.of());
        anchor = follow;
        mode = ResidentCommands.Mode.GUARD;
        bodies.forEach(body -> progress.put(body.id(), new MemberProgress()));
        tickFollow(bodies);
    }

    Optional<SquadAnchor> anchor() {
        return Optional.ofNullable(anchor);
    }

    /** Members keep places around the anchor, and hold where they are while it is out of reach. */
    private void tickFollow(List<Body> available) {
        long now = owner.server.overworld().getGameTime();
        if (now < nextFollow) return;
        nextFollow = now + FOLLOW_TICKS;
        if (SelectionOrders.forfeited(owner.server, owner.colony, anchor.commander())) {
            group.endCommand(EndReason.AUTHORITY_LOST);
            return;
        }
        var target = anchor.entity(owner.server);
        var with = new ArrayList<Body>();
        for (Body body : available) {
            if (target.filter(entity -> entity.level() == body.mob().level()
                && WorldSpaces.at(entity).sameRealm(WorldSpaces.at(body.mob()))).isPresent()) {
                with.add(body);
            } else {
                var member = progress.get(body.id());
                if (!member.parked || !orders.containsKey(body.id())) park(body, member);
                member.retryAt = 0;
            }
        }
        anchorLost = with.isEmpty();
        if (anchorLost) {
            anchorGround = null;
            return;
        }
        // Jumping, flying or swimming, the anchor leaves the squad around the last ground it had.
        var ground = SquadAnchor.ground(with.getFirst(), target.get()).orElse(anchorGround);
        if (ground == null) {
            for (Body body : with) {
                if (!orders.containsKey(body.id())) park(body, progress.get(body.id()));
            }
            return;
        }
        boolean moved = anchorGround == null || !anchorGround.sameRealm(ground)
            || anchorGround.cell().distSqr(ground.cell()) >= FOLLOW_SHIFT * FOLLOW_SHIFT;
        if (moved) anchorGround = ground;
        if (moved || with.stream().anyMatch(body -> followStopped(body, now))) {
            keepAround(with, moved, now);
        }
    }

    /** Whether a follower needs a new order although the anchor has not moved on. */
    private boolean followStopped(Body body, long now) {
        var member = progress.get(body.id());
        var order = orders.get(body.id());
        if (order == null || member.goal == null || member.parked) return now >= member.retryAt;
        if (order.engaged() || order.yieldingToDanger()) {
            member.resetDistance();
            return false;
        }
        // Passed over while it fought or caught up, a member may still be bound for a place the anchor has left.
        if (!anchorPlaces.contains(member.goal)) return true;
        if (holding(body, order)) {
            if (!order.destination().equals(member.goal)) return true;
            member.retries = 0;
            member.avoided = null;
            return false;
        }
        if (order.status() != ResidentCommands.Status.FAILED
            && !member.stalled(body, order.destination(), FOLLOW_TICKS)) return false;
        if (++member.retries > 2) {
            // It stays put for a while, then tries again. The way may be open by then.
            member.retryAt = now + RETRY_TICKS;
            member.retries = 0;
            park(body, member);
            return false;
        }
        member.avoided = member.goal;
        member.goal = null;
        return true;
    }

    private void keepAround(List<Body> bodies, boolean moved, long now) {
        double spacing = group.formation.spacing();
        var cells = SquadAnchor.around(bodies.getFirst(), anchorGround, bodies.size(), spacing);
        anchorPlaces = cells;
        var taken = new LinkedHashMap<UUID, WorldPos>();
        var moving = new ArrayList<Body>();
        for (Body body : bodies) {
            var member = progress.get(body.id());
            var order = orders.get(body.id());
            boolean placed = order != null && member.goal != null && !member.parked;
            double away = placed ? distance(body, anchorGround) : 0;
            boolean fighting = placed && away <= ABANDON_FIGHT
                && (order.engaged() || order.yieldingToDanger() || Combatant.get().engaged(body));
            // Those far behind keep going the same way for a moment instead of planning at every step of the anchor.
            boolean underway = placed && away > FAR && now - member.issued < LEG_TICKS
                && order.status() == ResidentCommands.Status.MOVING;
            boolean settled = placed && cells.contains(member.goal) && order.destination().equals(member.goal)
                && order.status() != ResidentCommands.Status.FAILED;
            if (fighting || underway || settled) {
                taken.put(body.id(), member.goal);
            } else if (moved && !member.parked || now >= member.retryAt) {
                moving.add(body);
            }
        }
        moving.sort(Comparator.comparingDouble(body -> distance(body, anchorGround)));
        for (Body body : moving) {
            var member = progress.get(body.id());
            boolean next = member.goal != null && cells.contains(member.goal) && !taken.containsValue(member.goal);
            var occupied = new ArrayList<>(taken.values());
            if (member.avoided != null) occupied.add(member.avoided);
            var slot = next && !member.parked ? Optional.of(member.goal)
                : SquadAnchor.slot(owner.commands, body, cells, occupied, spacing);
            if (slot.isEmpty()) {
                if (!orders.containsKey(body.id())) park(body, member);
                member.retryAt = now + RETRY_TICKS;
                continue;
            }
            taken.put(body.id(), slot.get());
            try {
                escort(body, member, slot.get(), now);
            } catch (IllegalArgumentException unavailable) {
                member.retryAt = now + RETRY_TICKS;
            }
        }
    }

    private void escort(Body body, MemberProgress member, WorldPos slot, long now) {
        int retries = member.retries;
        double away = distance(body, slot);
        var leg = away > FAR || retries > 0 ? PointRoute.leg(body, slot, retries > 0) : slot;
        Vec3 outward = Vec3.atLowerCornerOf(slot.cell().subtract(anchorGround.cell())).multiply(1, 0, 1);
        Vec3 facing = outward.lengthSqr() < .01 ? new Vec3(1, 0, 0) : outward.normalize();
        install(List.of(new ResidentCommands.Target(body, leg, ResidentCommands.Mode.GUARD, Optional.of(facing))));
        if (away > HURRY) orders.get(body.id()).hurry();
        member.start(slot);
        member.retries = retries;
        member.parked = false;
        member.issued = now;
    }

    private static double distance(Body body, WorldPos at) {
        return Math.sqrt(WorldSpaces.at(body.mob()).cell().distSqr(at.cell()));
    }

    private boolean elsewhere(UUID id, Body body) {
        var member = progress.get(id);
        return dimension != null && body.mob().level().dimension() != dimension && (member == null || !member.parked);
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
        } else if (order.status() == ResidentCommands.Status.FAILED || member.stalled(body, order.destination(), 1)) {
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
                install(List.of(hold(body, WorldSpaces.at(body.mob()))));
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
