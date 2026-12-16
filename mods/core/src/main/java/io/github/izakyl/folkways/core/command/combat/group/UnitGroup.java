package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.support.WorkStances;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class UnitGroup {
    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-combat");

    public enum Phase {
        IDLE,
        COLUMN,
        LINE,
        HOLDING,
        ENGAGING,
        WAITING,
        FAILED,
        REFORMING,
        WAITING_FOR_MEMBER,
        FAILED_WAITING
    }

    public enum CommandKind {
        NONE,
        DEPLOYMENT,
        DIRECT,
        ATTACK_MOVE,
        ATTACK,
        STOP
    }

    public enum EndReason {
        NONE,
        TARGET_DEFEATED,
        TARGET_LOST,
        OUT_OF_RANGE,
        TIMED_OUT,
        AUTHORITY_LOST,
        REPLACED,
        CANCELLED,
        FAILED,
        PARTIAL_FAILURE,
        NO_SURVIVORS,
        NO_SAFE_ANCHOR,
        REGROUP_TIMED_OUT,
        STOPPED,
        ROUTE_NO_PATH,
        ROUTE_MEMBER_BLOCKED,
        ROUTE_TIMED_OUT
    }

    private static final int PATROL_PAUSE = 20;
    private static final int POINT_TRAVEL_BUDGET = 2400;
    private static final int POINT_PATH_RETRIES = 3;
    private static final int POINT_RETRY_DELAY = 10;
    private static final int POINT_STALL_TICKS = 100;
    private static final int POINT_MEMBER_RECOVERIES = 2;
    private static final double POINT_COHESION = 3;
    private static final double POINT_REFERENCE_REACH = 2;

    private final UnitGroups owner;
    private final UUID id;
    final Set<UUID> members = new LinkedHashSet<>();
    private final Map<UUID, ResidentCommands.Order> orders = new LinkedHashMap<>();
    private Deployment deployment;
    private Phase phase = Phase.IDLE;
    private List<WorldPos> column = List.of();
    private int columnAt;
    private boolean adjustedColumn;
    private List<Deployment> patrol = List.of();
    private int patrolAt = -1;
    private long assembledSince = Long.MIN_VALUE;
    private ResidentCommands.Mode mode = ResidentCommands.Mode.HOLD;
    private PointRoute points;
    AreaLoot loot;
    private UUID commandId;
    private CommandKind commandKind = CommandKind.NONE;
    private EndReason endReason = EndReason.NONE;
    private boolean attacking;
    private boolean regrouping;
    private int regroupTicks;
    private long attackStarted;
    private boolean pointsCombatPaused;
    private final Set<UUID> failedMembers = new LinkedHashSet<>();
    private final Map<UUID, Double> pointClosest = new LinkedHashMap<>();
    private final Map<UUID, Integer> pointStalled = new LinkedHashMap<>();
    private final Map<UUID, Integer> pointRecoveries = new LinkedHashMap<>();
    private final Set<UUID> pointWaitingMembers = new LinkedHashSet<>();
    private int pointPathRetries;
    private long pointRetryAt;
    // The vehicle the squad rides as passengers, and the formation it gets down in; both are persisted.
    UUID aboard;
    Deployment.Formation formation;
    boolean changed;

    UnitGroup(UnitGroups owner, UUID id) {
        this.owner = owner;
        this.id = id;
    }

    public UUID id() {
        return id;
    }

    public Map<String, WeaponRules.Rule> weaponRules() {
        var rules = new LinkedHashMap<String, WeaponRules.Rule>();
        members.forEach(member -> owner.weaponRules(member).forEach((weapon, rule) ->
            rules.merge(weapon, rule, (left, right) -> {
                var mode = left.mode().ordinal() >= right.mode().ordinal() ? left.mode() : right.mode();
                double range = left.range() == 0 ? right.range()
                    : right.range() == 0 ? left.range() : Math.min(left.range(), right.range());
                return new WeaponRules.Rule(mode, range, left.indirect() && right.indirect());
            })));
        return Map.copyOf(rules);
    }

    public void weaponRule(String weapon, WeaponRules.Rule rule) {
        owner.requireGroup(this);
        if (weapon.isBlank() || weapon.length() > 256 || weaponRules().size() >= 256 && !weaponRules().containsKey(weapon)) {
            throw new IllegalArgumentException("invalid weapon rule category");
        }
        members.forEach(member -> owner.weaponRule(member, weapon, rule));
        owner.save();
    }

    public Set<UUID> members() {
        return Set.copyOf(members);
    }

    public Optional<UUID> aboard() {
        return Optional.ofNullable(aboard);
    }

    /** The squad's formation: its current deployment's, else the one it boarded in, else a loose line. */
    public Deployment.Formation formation() {
        return deployment != null ? deployment.formation() : formation != null ? formation : new Deployment.Formation(2);
    }

    /** Commands end; the squad rides the vehicle as one unit, remembering its formation. */
    void embark(UUID vehicle) {
        owner.requireGroup(this);
        Deployment.Formation kept = formation();
        release();
        aboard = vehicle;
        formation = kept;
    }

    public Phase phase() {
        if (phase == Phase.FAILED_WAITING) {
            return phase;
        }
        if (orders.values().stream().anyMatch(ResidentCommands.Order::yieldingToDanger)) {
            return Phase.WAITING_FOR_MEMBER;
        }
        if (attacking) {
            return Phase.ENGAGING;
        }
        if (orders.values().stream().anyMatch(ResidentCommands.Order::engaged)) {
            return Phase.ENGAGING;
        }
        // Entity movement can occur after this group's tick. Never expose a cached assembly
        // while a survivor has already left its assigned slot or yielded the command runner.
        return phase == Phase.HOLDING && !assembled(loaded()) ? Phase.LINE : phase;
    }

    /** Transient route and current stop; membership alone is persisted. */
    public List<Deployment> patrolRoute() {
        return patrol;
    }

    public int patrolStop() {
        return points == null ? patrolAt : points.stop();
    }

    /** Mandatory click points, including any one-time prefix before the cycle. */
    public List<WorldPos> pointRoute() {
        return points == null ? List.of() : points.points;
    }

    /** Open routes keep their authored history for append/cycle matching after completing the final dwell. */
    public boolean routeComplete() {
        return points != null && points.complete();
    }

    /** One authored point command, stable across appended points and internally replaced leg handles. */
    public Optional<UUID> pointCommandId() {
        return Optional.ofNullable(points).map(route -> route.commandId);
    }

    /** Generation changes for each external command, including page deployments, but never for an internal leg. */
    public Optional<UUID> commandId() {
        return Optional.ofNullable(commandId);
    }

    public CommandKind commandKind() {
        return commandKind;
    }

    public EndReason endReason() {
        return endReason;
    }

    public Set<UUID> failedMembers() {
        return Set.copyOf(failedMembers);
    }

    /** Position/status observation only; this never asks a navigator to find a path. */
    public int waitingMembers() {
        List<Body> bodies = loaded();
        int waiting = members.size() - bodies.size();
        if (phase == Phase.FAILED_WAITING) {
            return Math.min(
                members.size(),
                waiting + (int) bodies.stream().filter(body -> failedMembers.contains(body.id())).count());
        }
        boolean transit = points != null && !points.atStop() && !pointsCombatPaused;
        for (int n = 0; n < bodies.size(); n++) {
            Body body = bodies.get(n);
            ResidentCommands.Order order = orders.get(body.id());
            boolean ready =
                !pointWaitingMembers.contains(body.id())
                && order != null
                && order.boundTo(body)
                && !order.engaged()
                && !order.yieldingToDanger()
                && order.status() != ResidentCommands.Status.FAILED
                && order.status() != ResidentCommands.Status.RELEASED;
            if (ready) {
                ready =
                    transit
                    ? atPointSlot(body, n == 0 ? POINT_REFERENCE_REACH : POINT_COHESION)
                    : order.status() == ResidentCommands.Status.HOLDING
                    && WorkStances.standingIn(body.mob(), Stances.at(order.destination()));
            }
            if (!ready) {
                waiting++;
            }
        }
        return Math.min(members.size(), waiting);
    }

    public boolean attackMove() {
        return points != null && points.attackMove;
    }

    public int cycleStart() {
        return points == null ? -1 : points.cycleStart;
    }

    /** An accepted live queue can wait indefinitely at its last point for another click. */
    public boolean pointQueueOpen() {
        return points != null
            && points.appendable
            && !points.loops()
            && phase != Phase.IDLE
            && phase != Phase.FAILED
            && phase != Phase.FAILED_WAITING;
    }

    public Optional<WorldPos> captain() {
        return Optional.ofNullable(points).map(PointRoute::captain);
    }

    public Set<UUID> missing() {
        owner.requireGroup(this);
        Set<UUID> missing = new LinkedHashSet<>(members);
        loaded().forEach(body -> missing.remove(body.id()));
        return Set.copyOf(missing);
    }

    public Map<UUID, WorldPos> destinations() {
        Map<UUID, WorldPos> destinations = new LinkedHashMap<>();
        orders.forEach((member, order) -> destinations.put(member, order.destination()));
        return Map.copyOf(destinations);
    }

    public void add(Body body) {
        owner.add(this, body);
    }

    public void remove(UUID member) {
        owner.remove(this, member);
    }

    /** Move as a column, then restore the requested line. Holds until release. */
    public void move(Deployment intent) {
        deploy(intent, true);
    }

    /** Establish a line at the given endpoints without a preliminary column. */
    public void hold(Deployment intent) {
        deploy(intent, false);
    }

    /** Establish one interruptible guard formation, returning to its slots after combat or fear. */
    public void guard(Deployment intent) {
        begin(intent, false, ResidentCommands.Mode.GUARD);
        authored(CommandKind.DEPLOYMENT, UUID.randomUUID());
        points = null;
        patrol = List.of();
        patrolAt = -1;
    }

    /** Retreat as one actual squad; release and later deployments retain ownership of every retreat handle. */
    public void retreat(Deployment intent) {
        begin(intent, false, ResidentCommands.Mode.RETREAT);
        authored(CommandKind.DEPLOYMENT, UUID.randomUUID());
        points = null;
        patrol = List.of();
        patrolAt = -1;
    }

    /** Cycle through two to sixteen formations, assembling before leaving each stop. */
    public void patrol(List<Deployment> route) {
        owner.requireGroup(this);
        List<Deployment> next = List.copyOf(route);
        if (next.size() < 2 || next.size() > 16) {
            throw new IllegalArgumentException("a patrol needs two to sixteen stops");
        }
        // Reject the whole route before replacing any current member order.
        for (Deployment stop : next) {
            if (!next.getFirst().left().sameRealm(stop.left())) {
                throw new IllegalArgumentException("patrol stops must be in the same realm");
            }
            List<Body> bodies = loaded(stop);
            List<WorldPos> cells = stop.line(Math.max(1, bodies.size()));
            validate(bodies, cells);
        }
        begin(next.getFirst(), true, ResidentCommands.Mode.GUARD);
        authored(CommandKind.DEPLOYMENT, UUID.randomUUID());
        points = null;
        patrol = next;
        patrolAt = 0;
    }

    public void gather(WorldPos center, Vec3 front) {
        owner.requireGroup(this);
        Vec3 facing = new Vec3(front.x, 0, front.z).normalize();
        double half = Math.max(1, (members.size() - 1) + 1);
        Vec3 sideways = new Vec3(-facing.z, 0, facing.x).scale(half);
        Vec3 mid = Vec3.atBottomCenterOf(center.cell());
        move(
            new Deployment(
            center.at(BlockPos.containing(mid.subtract(sideways))),
            center.at(BlockPos.containing(mid.add(sideways))),
            facing,
            new Deployment.Formation(2)));
    }

    private void deploy(Deployment intent, boolean column) {
        begin(intent, column, ResidentCommands.Mode.HOLD);
        authored(CommandKind.DEPLOYMENT, UUID.randomUUID());
        points = null;
        patrol = List.of();
        patrolAt = -1;
    }

    private void begin(Deployment intent, boolean column, ResidentCommands.Mode mode) {
        owner.requireGroup(this);
        List<Body> bodies = loaded(intent);
        if (bodies.isEmpty()) {
            orders.values().forEach(ResidentCommands.Order::close);
            orders.clear();
            deployment = intent;
            this.mode = mode;
            phase = Phase.WAITING;
            assembledSince = Long.MIN_VALUE;
            adjustedColumn = false;
            return;
        }
        List<WorldPos> line = intent.line(bodies.size());
        validate(bodies, line);
        List<WorldPos> cells = line;
        if (column) {
            try {
                cells = terrainColumn(bodies, intent.column(bodies.size()));
            } catch (IllegalArgumentException unavailable) {
                cells = line;
                column = false;
            }
        }
        deployment = intent;
        this.mode = mode;
        adjustedColumn = column && !cells.equals(intent.column(bodies.size()));
        issue(bodies, cells, column ? Phase.COLUMN : Phase.LINE, mode);
    }

    private void authored(CommandKind kind, UUID generation) {
        loot = null;
        commandId = generation;
        commandKind = kind;
        endReason = EndReason.NONE;
        failedMembers.clear();
        attacking = false;
        regrouping = false;
        regroupTicks = 0;
        pointsCombatPaused = false;
        resetPointProgress();
    }

    void startAttack(List<ResidentCommands.Order> attacks) {
        owner.requireGroup(this);
        authored(CommandKind.ATTACK, UUID.randomUUID());
        clearRoute();
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
        attacks.forEach(order -> orders.put(order.resident(), order.allowDangerRetreat()));
        attacking = true;
        attackStarted = owner.server.overworld().getGameTime();
        phase = Phase.ENGAGING;
    }

    void stop(List<Body> bodies) {
        owner.requireGroup(this);
        authored(CommandKind.STOP, UUID.randomUUID());
        clearRoute();
        endReason = EndReason.STOPPED;
        regroup(bodies);
    }

    private void clearRoute() {
        points = null;
        patrol = List.of();
        patrolAt = -1;
        deployment = null;
        assembledSince = Long.MIN_VALUE;
        resetPointProgress();
    }

    private void tickAttack(List<Body> bodies) {
        long elapsed = owner.server.overworld().getGameTime() - attackStarted;
        for (var entry : orders.entrySet()) {
            ResidentCommands.Order order = entry.getValue();
            // A runner refusal can race the target's loss or bounds check. Its terminal reason
            // is more specific than Status.FAILED and must survive the squad's aggregation.
            if (order.attackEnd() == ResidentCommands.AttackEnd.FAILED
                || order.attackEnd() == ResidentCommands.AttackEnd.NONE
                && order.status() == ResidentCommands.Status.FAILED) {
                failedMembers.add(entry.getKey());
            }
        }
        boolean finished =
            orders.values().stream()
            .allMatch(
            order ->
                order.status() == ResidentCommands.Status.RELEASED
                    || order.status() == ResidentCommands.Status.FAILED
                    || !order.attackEnd().name().equals("NONE"));
        if (!finished && elapsed < 600) {
            return;
        }
        endReason =
            !finished
            ? EndReason.TIMED_OUT
            : orders.values().stream()
            .map(order -> attackReason(order.attackEnd().name()))
            .filter(reason -> reason != EndReason.NONE)
            .reduce(
            EndReason.NONE,
            (left, right) ->
                left == EndReason.NONE || left == EndReason.TARGET_DEFEATED
                    ? right
                    : left);
        if (!failedMembers.isEmpty()) {
            endReason = failedMembers.size() == orders.size() ? EndReason.FAILED : EndReason.PARTIAL_FAILURE;
        }
        if (endReason == EndReason.NONE) {
            endReason = EndReason.CANCELLED;
        }
        attacking = false;
        regroup(bodies);
    }

    private static EndReason attackReason(String name) {
        try {
            return EndReason.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return EndReason.FAILED;
        }
    }

    private void regroup(List<Body> bodies) {
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
        regrouping = true;
        regroupTicks = 0;
        if (bodies.isEmpty()) {
            failedWaiting(EndReason.NO_SURVIVORS);
            return;
        }
        try {
            PointRoute anchor = PointRoute.regroup(owner, bodies);
            deployment =
                new Deployment(anchor.captain(), anchor.captain(), anchor.front(), new Deployment.Formation(2, 1));
            mode = ResidentCommands.Mode.HOLD;
            issue(bodies, anchor.slots(bodies), Phase.REFORMING, mode);
            orders.values().forEach(ResidentCommands.Order::allowDangerRetreat);
        } catch (IllegalArgumentException unavailable) {
            failedWaiting(EndReason.NO_SAFE_ANCHOR);
        }
    }

    private void tickRegroup(List<Body> bodies) {
        if (bodies.isEmpty()) {
            failedWaiting(EndReason.NO_SURVIVORS);
            return;
        }
        // Fear and an asynchronously closing native weapon attack retain their existing runner;
        // do not replace or pull back those members while they yield to danger.
        if (orders.values().stream().anyMatch(ResidentCommands.Order::yieldingToDanger)) {
            phase = Phase.WAITING_FOR_MEMBER;
            assembledSince = Long.MIN_VALUE;
            return;
        }
        if (orders.values().stream().anyMatch(ResidentCommands.Order::engaged)) {
            phase = Phase.ENGAGING;
            assembledSince = Long.MIN_VALUE;
            return;
        }
        if (++regroupTicks >= 1200) {
            failedWaiting(EndReason.REGROUP_TIMED_OUT);
            return;
        }
        if (orders.values().stream().anyMatch(order -> order.status() == ResidentCommands.Status.FAILED)) {
            orders.forEach(
                (id, order) -> {
                    if (order.status() == ResidentCommands.Status.FAILED) {
                        failedMembers.add(id);
                    }
                });
            failedWaiting(EndReason.FAILED);
            return;
        }
        if (changed || bodies.size() != orders.size()) {
            // Preserve the safe anchor and existing slots; only newcomers require a fresh local
            // assembly.
            changed = false;
            if (bodies.stream()
                .anyMatch(body -> !orders.containsKey(body.id()) || !orders.get(body.id()).boundTo(body))) {
                try {
                    PointRoute anchor = new PointRoute(owner, bodies, List.of(deployment.left()), -1);
                    issue(bodies, anchor.slots(bodies, deployment.left()), Phase.REFORMING, mode);
                    orders.values().forEach(ResidentCommands.Order::allowDangerRetreat);
                } catch (IllegalArgumentException unavailable) {
                    failedWaiting(EndReason.NO_SAFE_ANCHOR);
                }
                return;
            }
        }
        if (bodies.size() != members.size()
            || !assembled(bodies)
            || orders.values().stream().anyMatch(ResidentCommands.Order::engaged)) {
            phase = bodies.size() != members.size() ? Phase.WAITING_FOR_MEMBER : Phase.REFORMING;
            assembledSince = Long.MIN_VALUE;
            return;
        }
        long now = owner.server.overworld().getGameTime();
        if (assembledSince == Long.MIN_VALUE) {
            assembledSince = now;
        }
        if (now - assembledSince < PATROL_PAUSE) {
            phase = Phase.REFORMING;
            return;
        }
        regrouping = false;
        phase = Phase.HOLDING;
    }

    private void failedWaiting(EndReason reason) {
        LOGGER.warn(
            "squad={} command={} waits={} stop={} captain={} travelTicks={} members={} missing={} blocked={}",
            id,
            commandId,
            reason,
            patrolStop(),
            points == null ? null : points.captain(),
            points == null ? regroupTicks : points.travellingTicks(),
            members.size(),
            members.size() - loaded().size(),
            failedMembers);
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
        attacking = false;
        regrouping = false;
        endReason = reason;
        phase = Phase.FAILED_WAITING;
    }

    public void release() {
        owner.requireGroup(this);
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
        deployment = null;
        points = null;
        patrol = List.of();
        patrolAt = -1;
        assembledSince = Long.MIN_VALUE;
        mode = ResidentCommands.Mode.HOLD;
        adjustedColumn = false;
        phase = Phase.IDLE;
        loot = null;
        commandId = null;
        commandKind = CommandKind.NONE;
        attacking = false;
        regrouping = false;
        resetPointProgress();
    }

    void startPoints(PointRoute route) {
        owner.requireGroup(this);
        List<Body> bodies = loaded();
        List<WorldPos> slots = route.slots(bodies);
        // The exact Deployment API retains its line endpoints. Click routes use their own centered
        // slots.
        Deployment previous = deployment;
        deployment = new Deployment(route.captain(), route.captain(), route.front(), new Deployment.Formation(2, 1));
        ResidentCommands.Mode nextMode = route.attackMove ? ResidentCommands.Mode.GUARD : ResidentCommands.Mode.HOLD;
        try {
            issue(bodies, slots, Phase.LINE, nextMode);
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            deployment = previous;
            throw rejected;
        }
        points = route;
        mode = nextMode;
        if (route.attackMove) {
            orders.values().forEach(ResidentCommands.Order::deliberateGuard);
        }
        authored(route.attackMove ? CommandKind.ATTACK_MOVE : CommandKind.DIRECT, route.commandId);
        patrol = List.of();
        patrolAt = -1;
    }

    boolean hasPointQueue() {
        return loot == null && points != null && (points.appendable || points.points.size() == 1);
    }

    void appendPoint(List<Body> bodies, WorldPos point) {
        owner.requireGroup(this);
        if (!hasPointQueue()
            || points.loops()
            || phase == Phase.IDLE
            || phase == Phase.FAILED
            || phase == Phase.FAILED_WAITING
            || bodies.size() != members.size()
            || bodies.stream()
            .anyMatch(
            body ->
                !members.contains(body.id())
                    || owner.commands
                    .current(body.id())
                    .filter(
                    order ->
                        order == orders.get(body.id())
                            && order.boundTo(body)
                            && order.status()
                            != ResidentCommands.Status
                            .FAILED
                            && order.status()
                            != ResidentCommands.Status
                            .RELEASED)
                    .isEmpty())) {
            throw new IllegalArgumentException("point queue no longer owns the complete selection");
        }
        points.append(bodies, point);
    }

    void removeMember(UUID member) {
        members.remove(member);
        ResidentCommands.Order order = orders.remove(member);
        if (order != null) {
            order.close();
        }
        changed = true;
    }

    void tick() {
        if ((!attacking && !regrouping && deployment == null)
            || phase == Phase.FAILED
            || phase == Phase.FAILED_WAITING) {
            return;
        }
        // A passenger may cross realms and cannot make progress on foot until the vehicle lets them out.
        List<Body> membersHere = loaded(null);
        if (membersHere.stream().anyMatch(Vehicles::carried)) {
            if (attacking) attackStarted++;
            return;
        }
        for (Body body : membersHere) {
            if (deployment != null && !deployment.left().sameRealm(WorldSpaces.at(body.mob()))) continue;
            ResidentCommands.Order order = orders.get(body.id());
            if (order != null && owner.commands.current(body.id()).filter(current -> current != order).isPresent()) {
                // A direct individual order takes the member out of formation without touching its
                // new handle.
                owner.remove(this, body.id());
            } else if (order != null && !order.boundTo(body)) {
                // Unload and reload can occur between group ticks. The old entity's released handle
                // is not
                // an individual release of the newly loaded entity with the same persistent
                // membership.
                changed = true;
            } else if (order != null && order.status() == ResidentCommands.Status.RELEASED && !attacking) {
                owner.remove(this, body.id());
            }
        }
        List<Body> bodies = loaded();
        if (attacking) {
            tickAttack(bodies);
            return;
        }
        if (regrouping) {
            tickRegroup(bodies);
            return;
        }
        Set<UUID> present = new LinkedHashSet<>();
        bodies.forEach(body -> present.add(body.id()));
        if (points != null) {
            tickPoints(bodies, present);
            return;
        }
        if (changed || !present.equals(orders.keySet())) {
            changed = false;
            try {
                begin(deployment, true, mode);
            } catch (IllegalArgumentException unavailable) {
                fail();
            }
            return;
        }
        if (orders.values().stream().anyMatch(order -> order.status() == ResidentCommands.Status.FAILED)) {
            if (phase == Phase.COLUMN && adjustedColumn) {
                // Local standing room is not proof that a height-adjusted transit slot is
                // reachable.
                // Abandon that optional staging once; the exact final line still gets only one
                // attempt.
                try {
                    List<WorldPos> line = deployment.line(bodies.size());
                    validate(bodies, line);
                    issue(bodies, line, Phase.LINE, mode);
                } catch (IllegalArgumentException unavailable) {
                    fail();
                }
            } else {
                fail();
            }
        } else if (mode == ResidentCommands.Mode.GUARD
            && orders.values().stream().anyMatch(ResidentCommands.Order::engaged)) {
            assembledSince = Long.MIN_VALUE;
        } else if (phase == Phase.HOLDING && !assembled(bodies)) {
            phase = Phase.LINE;
            assembledSince = Long.MIN_VALUE;
        } else if (assembled(bodies)) {
            if (phase == Phase.COLUMN) {
                try {
                    if (++columnAt < bodies.size()) {
                        Body next = bodies.get(columnAt);
                        orders.get(next.id()).close();
                        orders.put(next.id(), order(next, column.get(columnAt), mode));
                        return;
                    }
                    List<WorldPos> line = deployment.line(bodies.size());
                    validate(bodies, line);
                    issue(bodies, line, Phase.LINE, mode);
                } catch (IllegalArgumentException unavailable) {
                    fail();
                }
            } else {
                phase = Phase.HOLDING;
                if (!patrol.isEmpty()) {
                    long now = owner.server.overworld().getGameTime();
                    if (assembledSince == Long.MIN_VALUE) {
                        assembledSince = now;
                    }
                    if (now - assembledSince >= PATROL_PAUSE) {
                        int next = (patrolAt + 1) % patrol.size();
                        try {
                            begin(patrol.get(next), true, ResidentCommands.Mode.GUARD);
                            patrolAt = next;
                        } catch (IllegalArgumentException unavailable) {
                            fail();
                        }
                    }
                }
            }
        }
    }

    private void tickPoints(List<Body> bodies, Set<UUID> present) {
        if (bodies.isEmpty()) {
            orders.values().forEach(ResidentCommands.Order::close);
            orders.clear();
            assembledSince = Long.MIN_VALUE;
            phase = Phase.WAITING;
            if (members.isEmpty()) {
                failedWaiting(EndReason.NO_SURVIVORS);
            }
            return;
        }
        if (points.atStop() && mode == ResidentCommands.Mode.HOLD) {
            orders.values().stream()
                .filter(order -> owner.commands.current(order.resident()).orElse(null) == order)
                .forEach(ResidentCommands.Order::allowDangerRetreat);
        }
        if (orders.values().stream().anyMatch(ResidentCommands.Order::yieldingToDanger)) {
            pointsCombatPaused = true;
            assembledSince = Long.MIN_VALUE;
            return;
        }
        if (mode == ResidentCommands.Mode.GUARD && orders.values().stream().anyMatch(ResidentCommands.Order::engaged)) {
            pointsCombatPaused = true;
            assembledSince = Long.MIN_VALUE;
            return;
        }
        if (changed || !present.equals(orders.keySet())) {
            if (owner.server.overworld().getGameTime() < pointRetryAt) {
                return;
            }
            changed = false;
            try {
                issue(
                    bodies,
                    points.slots(bodies, points.captain(), destinations(), Set.of(), Set.of()),
                    Phase.LINE,
                    mode);
                resetPointTracking();
            } catch (IllegalArgumentException unavailable) {
                pointPathFailure(present, EndReason.ROUTE_NO_PATH);
            }
            return;
        }
        // A retained unloaded member still owes this mandatory stop. Present members may
        // approach it, but cannot complete its dwell or advance the authored queue alone.
        // A tight loot stop need not fit an exact guard formation once everyone can interact.
        boolean assembled = bodies.size() == members.size()
            && (assembled(bodies) || loot != null && points.atStop() && loot.withinReach(bodies));
        if (!points.complete() && (!points.atStop() || !assembled) && !(pointsCombatPaused && assembled)) {
            points.travelling();
            if (points.travellingTicks() >= POINT_TRAVEL_BUDGET) {
                members.stream().filter(member -> !present.contains(member)).forEach(failedMembers::add);
                bodies.stream()
                    .filter(
                    body -> {
                        ResidentCommands.Order order = orders.get(body.id());
                        return order == null
                            || !order.boundTo(body)
                            || order.status() != ResidentCommands.Status.HOLDING
                            || !WorkStances.standingIn(body.mob(), Stances.at(order.destination()));
                    })
                    .forEach(body -> failedMembers.add(body.id()));
                if (failedMembers.isEmpty()) {
                    failedMembers.addAll(present);
                }
                pointFailure(EndReason.ROUTE_TIMED_OUT);
                return;
            }
        }
        long now = owner.server.overworld().getGameTime();
        if (now < pointRetryAt) {
            return;
        }
        // A failed exact slot need not interrupt a loot dwell or a ready transit step.
        boolean lootReady = loot != null && (points.atStop() || pointsCombatPaused ? assembled : pointCohesive(bodies));
        Set<UUID> blocked = lootReady ? Set.of() : pointBlocked(bodies);
        if (!blocked.isEmpty()) {
            recoverPointMembers(bodies, blocked);
            return;
        }
        if (pointsCombatPaused) {
            phase = bodies.size() == members.size() ? Phase.REFORMING : Phase.WAITING_FOR_MEMBER;
            if (!assembled) {
                assembledSince = Long.MIN_VALUE;
                return;
            }
            if (assembledSince == Long.MIN_VALUE) {
                assembledSince = now;
            }
            if (now - assembledSince < PATROL_PAUSE) {
                return;
            }
            pointsCombatPaused = false;
            if (!points.atStop()) {
                assembledSince = Long.MIN_VALUE;
            }
        }
        try {
            if (points.atStop()) {
                if (!assembled) {
                    phase = bodies.size() == members.size() ? Phase.LINE : Phase.WAITING_FOR_MEMBER;
                    assembledSince = Long.MIN_VALUE;
                    return;
                }
                phase = Phase.HOLDING;
                if (assembledSince == Long.MIN_VALUE) {
                    assembledSince = now;
                }
                if (now - assembledSince < PATROL_PAUSE) {
                    return;
                }
                if (!points.hasNext()) {
                    points.completed();
                    if (loot != null) {
                        continueLoot(loot.arrived(bodies));
                    }
                    return;
                }
                points.nextStop();
                resetPointProgress();
            } else {
                assembledSince = Long.MIN_VALUE;
                phase = Phase.LINE;
                if (!pointCohesive(bodies)) {
                    return;
                }
            }
            Optional<WorldPos> advance = points.advance(bodies);
            if (advance.isEmpty()) {
                pointPathFailure(Set.of(bodies.getFirst().id()), EndReason.ROUTE_NO_PATH);
                return;
            }
            WorldPos next = advance.get();
            List<WorldPos> slots = points.slots(bodies, next, destinations(), present, Set.of());
            mode = points.attackMove ? ResidentCommands.Mode.GUARD : ResidentCommands.Mode.HOLD;
            issue(bodies, slots, Phase.LINE, mode);
            points.advanced(next);
            resetPointProgress();
        } catch (PointRoute.Unavailable unavailable) {
            pointPathFailure(Set.of(unavailable.member), EndReason.ROUTE_NO_PATH);
        } catch (IllegalArgumentException unavailable) {
            pointPathFailure(present, EndReason.ROUTE_NO_PATH);
        }
    }

    private boolean pointCohesive(List<Body> bodies) {
        var reference = bodies.getFirst().mob();
        return WorldSpaces.world(reference.level(), points.captain())
            .filter(
            at ->
                reference.position().distanceToSqr(at)
                    <= POINT_REFERENCE_REACH * POINT_REFERENCE_REACH)
            .isPresent()
            && bodies.stream().allMatch(body -> atPointSlot(body, POINT_COHESION));
    }

    private boolean atPointSlot(Body body, double reach) {
        ResidentCommands.Order order = orders.get(body.id());
        return order != null
            && order.boundTo(body)
            && WorldSpaces.world(body.mob().level(), order.destination())
            .filter(at -> body.mob().position().distanceToSqr(at) <= reach * reach)
            .isPresent();
    }

    private Set<UUID> pointBlocked(List<Body> bodies) {
        Set<UUID> blocked = new LinkedHashSet<>();
        for (Body body : bodies) {
            ResidentCommands.Order order = orders.get(body.id());
            if (order.status() == ResidentCommands.Status.FAILED) {
                blocked.add(body.id());
                continue;
            }
            if (WorkStances.standingIn(body.mob(), Stances.at(order.destination()))) {
                pointStalled.remove(body.id());
                pointClosest.remove(body.id());
                continue;
            }
            double distance =
                WorldSpaces.world(body.mob().level(), order.destination())
                .map(at -> at.distanceTo(body.mob().position()))
                .orElse(Double.MAX_VALUE);
            if (distance < pointClosest.getOrDefault(body.id(), Double.MAX_VALUE) - .5) {
                pointClosest.put(body.id(), distance);
                pointStalled.put(body.id(), 0);
            } else if (pointStalled.merge(body.id(), 1, Integer::sum) >= POINT_STALL_TICKS) {
                blocked.add(body.id());
            }
        }
        return blocked;
    }

    private void recoverPointMembers(List<Body> bodies, Set<UUID> blocked) {
        if (blocked.stream().anyMatch(id -> pointRecoveries.getOrDefault(id, 0) >= POINT_MEMBER_RECOVERIES)) {
            failedMembers.addAll(blocked);
            pointFailure(EndReason.ROUTE_MEMBER_BLOCKED);
            return;
        }
        try {
            List<WorldPos> slots = points.slots(bodies, points.captain(), destinations(), blocked, blocked);
            List<ResidentCommands.Target> targets = new ArrayList<>();
            for (int n = 0; n < bodies.size(); n++) {
                Body body = bodies.get(n);
                if (blocked.contains(body.id())) {
                    targets.add(target(body, slots.get(n), mode));
                }
            }
            List<ResidentCommands.Order> replacements = owner.commands.replace(targets);
            for (ResidentCommands.Order replacement : replacements) {
                if (mode == ResidentCommands.Mode.GUARD) {
                    replacement.deliberateGuard();
                }
                ResidentCommands.Order old = orders.put(replacement.resident(), replacement);
                if (old != null) {
                    old.close();
                }
                pointRecoveries.merge(replacement.resident(), 1, Integer::sum);
                pointClosest.remove(replacement.resident());
                pointStalled.remove(replacement.resident());
            }
            pointPathRetries = 0;
            pointWaitingMembers.removeAll(blocked);
            pointRetryAt = owner.server.overworld().getGameTime() + POINT_RETRY_DELAY;
            assembledSince = Long.MIN_VALUE;
            phase = Phase.LINE;
        } catch (IllegalArgumentException unavailable) {
            pointPathFailure(blocked, EndReason.ROUTE_MEMBER_BLOCKED);
        }
    }

    private void pointFailure(EndReason reason) {
        if (loot == null) {
            failedWaiting(reason);
            return;
        }
        failedMembers.clear();
        List<Body> bodies = loaded();
        if (continueLoot(loot.skip(bodies))) {
            return;
        }
        // A completed route still holds its final slots. Hold locally instead of retrying the skipped stop.
        UUID generation = commandId;
        try {
            startPoints(PointRoute.regroup(owner, bodies));
            commandId = generation;
            points.completed();
            phase = Phase.HOLDING;
        } catch (IllegalArgumentException unavailable) {
            failedWaiting(EndReason.NO_SAFE_ANCHOR);
        }
    }

    private boolean continueLoot(Optional<PointRoute> next) {
        AreaLoot task = loot;
        loot = null;
        if (next.isEmpty()) {
            return false;
        }
        // Keep the same command while moving between stops.
        UUID generation = commandId;
        startPoints(next.get());
        commandId = generation;
        loot = task;
        return true;
    }

    private void pointPathFailure(Set<UUID> blocked, EndReason reason) {
        assembledSince = Long.MIN_VALUE;
        pointWaitingMembers.addAll(blocked);
        if (++pointPathRetries >= POINT_PATH_RETRIES) {
            failedMembers.addAll(pointWaitingMembers);
            pointFailure(reason);
            return;
        }
        phase = Phase.WAITING_FOR_MEMBER;
        pointRetryAt = owner.server.overworld().getGameTime() + (long) POINT_RETRY_DELAY * pointPathRetries;
    }

    private void resetPointTracking() {
        pointClosest.clear();
        pointStalled.clear();
    }

    private void resetPointProgress() {
        resetPointTracking();
        pointRecoveries.clear();
        pointWaitingMembers.clear();
        pointPathRetries = 0;
        pointRetryAt = 0;
    }

    private boolean assembled(List<Body> bodies) {
        return !orders.isEmpty()
            && bodies.size() == orders.size()
            && bodies.stream()
            .allMatch(
            body -> {
                ResidentCommands.Order order = orders.get(body.id());
                return order != null
                    && order.boundTo(body)
                    && order.status() == ResidentCommands.Status.HOLDING
                    && WorkStances.standingIn(body.mob(), Stances.at(order.destination()));
            });
    }

    private void issue(List<Body> bodies, List<WorldPos> cells, Phase next, ResidentCommands.Mode mode) {
        List<ResidentCommands.Target> targets = new ArrayList<>();
        for (int n = 0; n < bodies.size(); n++) {
            Body body = bodies.get(n);
            WorldPos target = next == Phase.COLUMN && n > 0 ? WorldSpaces.at(body.mob()) : cells.get(n);
            targets.add(target(body, target, mode));
        }
        List<ResidentCommands.Order> replacements = owner.commands.replace(targets);
        if (points != null && mode == ResidentCommands.Mode.GUARD) {
            replacements.forEach(ResidentCommands.Order::deliberateGuard);
        }
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
        column = next == Phase.COLUMN ? List.copyOf(cells) : List.of();
        if (next != Phase.COLUMN) {
            adjustedColumn = false;
        }
        columnAt = 0;
        replacements.forEach(order -> orders.put(order.resident(), order));
        phase = next;
        changed = false;
        assembledSince = Long.MIN_VALUE;
    }

    private ResidentCommands.Order order(Body body, WorldPos destination, ResidentCommands.Mode mode) {
        return owner.commands.replace(List.of(target(body, destination, mode))).getFirst();
    }

    private ResidentCommands.Target target(Body body, WorldPos destination, ResidentCommands.Mode mode) {
        ServerLevel level = (ServerLevel) body.mob().level();
        var point = deployment.left();
        Vec3 from = WorldSpaces.world(level, point).orElseThrow();
        var offset = BlockPos.containing(Vec3.atLowerCornerOf(point.cell()).add(deployment.front().scale(10)));
        Vec3 front = WorldSpaces.world(level, point.at(offset)).orElseThrow().subtract(from).normalize();
        return new ResidentCommands.Target(
            body, destination, mode, mode == ResidentCommands.Mode.RETREAT ? Optional.empty() : Optional.of(front));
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

    /** Transit slots may follow at most two blocks of local rise/drop; the final line remains exact. */
    private List<WorldPos> terrainColumn(List<Body> bodies, List<WorldPos> planned) {
        List<WorldPos> cells = new ArrayList<>(bodies.size());
        for (int n = 0; n < bodies.size(); n++) {
            Body body = bodies.get(n);
            ServerLevel level = (ServerLevel) body.mob().level();
            WorldPos desired = planned.get(n);
            WorldPos found = null;
            for (int dy : new int[] {0, -1, 1, -2, 2}) {
                WorldPos candidate = desired.at(desired.cell().offset(0, dy, 0));
                if (!candidate.sameRealm(WorldSpaces.at(body.mob())) || !candidate.in(level)) {
                    continue;
                }
                var feet = candidate.block(level);
                if (!level.hasChunksAt(feet.offset(-1, -1, -1), feet.offset(1, 2, 1))
                    || !Footing.withFeetAt(level, feet)
                    || !level.getFluidState(feet).isEmpty()
                    || !level.getFluidState(feet.above()).isEmpty()
                    || WalkNodeEvaluator.getPathTypeStatic(
                    new PathfindingContext(level, body.mob()), feet.mutable())
                    != PathType.WALKABLE
                    || cells.contains(candidate)) {
                    continue;
                }
                owner.commands.validate(body, candidate);
                found = candidate;
                break;
            }
            if (found == null) {
                throw new IllegalArgumentException("a transit column slot has no safe local footing");
            }
            cells.add(found);
        }
        return List.copyOf(cells);
    }

    private List<Body> loaded() {
        return loaded(deployment);
    }

    private List<Body> loaded(Deployment intent) {
        return members.stream()
            .map(owner::loaded)
            .flatMap(Optional::stream)
            .filter(body -> intent == null || intent.left().sameRealm(WorldSpaces.at(body.mob())))
            .toList();
    }

    private void fail() {
        if (points != null || commandKind == CommandKind.ATTACK || commandKind == CommandKind.STOP) {
            failedWaiting(EndReason.FAILED);
            return;
        }
        orders.values().forEach(ResidentCommands.Order::close);
        orders.clear();
        phase = Phase.FAILED;
    }
}
