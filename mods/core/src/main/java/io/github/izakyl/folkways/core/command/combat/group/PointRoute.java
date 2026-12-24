package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.combat.api.GroupRoute;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Authored clicks and preferred destinations. Each member advances its own cursor. */
final class PointRoute {
    private static final int MAX_POINTS = 16;
    private static final int PATH_ATTEMPTS = 12;

    final UUID commandId = UUID.randomUUID();
    final boolean attackMove;
    List<WorldPos> points;
    int cycleStart;
    boolean appendable;

    private final UnitGroups owner;
    private final List<Map<UUID, Slot>> stops = new ArrayList<>();

    private record Slot(WorldPos at, AABB bounds) {
        Slot(Body body, WorldPos at) {
            this(at, body.mob().getBoundingBox().move(
                Vec3.atBottomCenterOf(at.cell()).subtract(body.mob().position())).inflate(.05));
        }
    }

    PointRoute(UnitGroups owner, List<Body> bodies, List<WorldPos> points, int cycleStart,
               boolean appendable, boolean attackMove) {
        this.owner = owner;
        this.points = List.copyOf(points);
        this.cycleStart = cycleStart;
        this.appendable = appendable;
        this.attackMove = attackMove;
        if (bodies.isEmpty() || points.isEmpty() || points.size() > MAX_POINTS
            || (cycleStart == -1 ? points.size() != 1 : cycleStart < 0 || cycleStart >= points.size() - 1)
            || new HashSet<>(points).size() != points.size()) {
            throw new IllegalArgumentException("invalid point route or cycle");
        }
        for (var point : points) stops.add(plan(bodies, point));
    }

    boolean loops() {
        return cycleStart >= 0;
    }

    void append(List<Body> bodies, WorldPos point) {
        if (loops() || bodies.isEmpty()) throw new IllegalArgumentException("this point queue is not open");
        int existing = points.indexOf(point);
        if (existing == points.size() - 1) throw new IllegalArgumentException("a cycle requires two distinct points");
        if (existing < 0 && points.size() >= MAX_POINTS) throw new IllegalArgumentException("point queue is full");
        var slots = plan(bodies, point);
        if (existing >= 0) {
            cycleStart = existing;
        } else {
            var next = new ArrayList<>(points);
            next.add(point);
            points = List.copyOf(next);
            stops.add(slots);
        }
        appendable = true;
    }

    private Map<UUID, Slot> plan(List<Body> bodies, WorldPos point) {
        if (!points.getFirst().sameRealm(point)) throw new IllegalArgumentException("route crosses realms");
        var first = bodies.getFirst();
        if (!GroupRoute.safe(first, point)) throw new IllegalArgumentException("unsafe click");
        var slots = new HashMap<UUID, Slot>();
        Set<WorldPos> nearby = bodies.size() == 1 ? Set.of(point) : nearby(first, point, bodies.size());
        for (var body : bodies) slots.put(body.id(), assign(body, point, slots, nearby));
        return slots;
    }

    private Set<WorldPos> nearby(Body body, WorldPos point, int count) {
        return GroupRoute.connected(body, point, Math.max(3, (int) Math.ceil(Math.sqrt(count))));
    }

    private Slot assign(Body body, WorldPos point, Map<UUID, Slot> slots, Set<WorldPos> nearby) {
        owner.commands.validate(body, point);
        // Prefer cells on the member's side of the click to limit crossings on arrival.
        var from = WorldSpaces.at(body.mob()).cell();
        var candidates = nearby.stream()
            .sorted(Comparator.comparingDouble((WorldPos at) -> at.cell().distSqr(point.cell()))
                .thenComparingDouble(at -> at.cell().distSqr(from)))
            .toList();
        for (var at : candidates) {
            var slot = free(body, at, slots);
            if (slot.isPresent()) return slot.get();
        }
        // A narrow click can still be used by members passing through at different times.
        return new Slot(body, point);
    }

    private Optional<Slot> free(Body body, WorldPos at, Map<UUID, Slot> slots) {
        if (!GroupRoute.safe(body, at)) return Optional.empty();
        var candidate = new Slot(body, at);
        if (slots.values().stream().anyMatch(slot -> slot.bounds.intersects(candidate.bounds))) return Optional.empty();
        try {
            owner.commands.validate(body, at);
            return Optional.of(candidate);
        } catch (IllegalArgumentException unavailable) {
            return Optional.empty();
        }
    }

    WorldPos destination(Body body, int stop) {
        var slots = stops.get(stop);
        var point = points.get(stop);
        return slots.computeIfAbsent(body.id(), id -> assign(body, point, slots, nearby(body, point, slots.size() + 1))).at;
    }

    void remove(UUID member) {
        for (var slots : stops) slots.remove(member);
    }

    /** Keep the exact click and every healthy member's destination intact during a retry. */
    Optional<WorldPos> alternative(Body body, int stop, WorldPos previous) {
        var point = points.get(stop);
        var slots = stops.get(stop);
        if (destination(body, stop).equals(point) || !GroupRoute.safe(body, point)) return Optional.empty();
        var mob = body.mob();
        int probes = 0;
        for (var at : nearby(body, point, slots.size())) {
            if (at.equals(previous)) continue;
            var candidate = free(body, at, slots);
            if (candidate.isEmpty()) continue;
            if (++probes > PATH_ATTEMPTS) break;
            var feet = at.block(mob.level());
            if (!Reach.standingAt(mob.position(), feet)) {
                var path = mob.getNavigation().createPath(Set.of(feet), 0);
                if (path == null || !path.canReach()) continue;
            }
            slots.put(body.id(), candidate.get());
            return Optional.of(at);
        }
        return Optional.empty();
    }

    /** A valid click may be beyond the navigator's horizon. Only this member takes the intermediate leg. */
    static WorldPos leg(Body body, WorldPos destination, boolean recovering) {
        var mob = body.mob();
        var level = mob.level();
        if (!destination.in(level) || !destination.sameRealm(WorldSpaces.at(mob))) return destination;
        var path = mob.getNavigation().createPath(Set.of(destination.block(level)), 0);
        if (path == null || path.canReach() && !recovering) return destination;
        // A long detour can move away from the goal for longer than the stall budget.
        // On recovery measure progress towards a nearby node on this resident's own path.
        int last = path.getNodeCount() - 1;
        if (recovering) last = Math.min(last, path.getNextNodeIndex() + 6);
        for (int i = last; i > path.getNextNodeIndex(); i--) {
            var node = path.getNode(i);
            var candidate = WorldPos.of(level, new BlockPos(node.x, node.y, node.z));
            if (candidate.sameRealm(destination) && GroupRoute.safe(body, candidate)
                && !Reach.standingAt(mob.position(), candidate.block(level))) {
                return candidate;
            }
        }
        return destination;
    }
}
