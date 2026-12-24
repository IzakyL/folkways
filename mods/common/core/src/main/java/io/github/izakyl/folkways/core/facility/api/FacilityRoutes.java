package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Places a facility is sent to one after another. Any manual routine that takes a picked position can be queued: the
 * next leg starts once the run of the last one is over and, for a drive that travels on after taking its order, once
 * the drive has {@linkplain Signal#travel arrived}. Queueing a place already on the route closes it there, and the
 * facility then patrols the loop until it gets another order. A leg that fails, or whose order something else replaced,
 * ends the route. Routes live only in memory.
 */
final class FacilityRoutes {
    /** The most places on one route; those already visited make room for new ones. */
    static final int MAX_LEGS = 16;
    /** How near an earlier place, in blocks across the ground, a queued one closes the loop there. */
    private static final double CLOSES = 1.5;
    /** A loop whose legs end at once starts no more than one in this many ticks. */
    private static final int LOOP_PERIOD = 20;

    private final DefinedFacilities service;

    record Leg(String trigger, String routine, Map<String, Value> arguments) {
        Leg {
            arguments = Map.copyOf(arguments);
        }

        BlockPos cell() {
            return Value.blockPosition(arguments.get("target")).orElseThrow();
        }
    }

    static final class Route {
        // Visited places stay, so that a loop can be closed at one of them.
        private final List<Leg> legs = new ArrayList<>();
        private int current;
        private int cycleStart = -1;
        // Its run is over; the drive may still be on its way.
        private boolean sent;
        private long startedAt;

        private Route(Leg first) {
            legs.add(first);
        }

        private Leg leg() {
            return legs.get(current);
        }

        private int next() {
            return current + 1 < legs.size() ? current + 1 : cycleStart;
        }

        /** Leaves only the leg under way, followed by this one. */
        private void replace(Leg next) {
            Leg now = leg();
            legs.clear();
            legs.add(now);
            legs.add(next);
            current = 0;
            cycleStart = -1;
        }

        /** Adds a place or closes the loop; the reason when it can do neither. */
        private Optional<String> add(Leg leg) {
            if (cycleStart >= 0) {
                return Optional.of("route_closed");
            }
            if (legs.get(legs.size() - 1).cell().equals(leg.cell())) {
                return Optional.of("cycle_too_short");
            }
            int closing = closing(leg.cell());
            if (closing >= 0) {
                cycleStart = closing;
                return Optional.empty();
            }
            if (legs.size() >= MAX_LEGS) {
                if (current == 0) {
                    return Optional.of("queue_full");
                }
                legs.remove(0);
                current--;
            }
            legs.add(leg);
            return Optional.empty();
        }

        private int closing(BlockPos cell) {
            int nearest = -1;
            double least = CLOSES * CLOSES;
            for (int index = 0; index < legs.size() - 1; index++) {
                BlockPos at = legs.get(index).cell();
                double x = at.getX() - cell.getX();
                double z = at.getZ() - cell.getZ();
                double distance = x * x + z * z;
                if (Math.abs(at.getY() - cell.getY()) <= 1 && distance <= least) {
                    nearest = index;
                    least = distance;
                }
            }
            return nearest;
        }
    }

    FacilityRoutes(DefinedFacilities service) {
        this.service = service;
    }

    /** Whether positions picked for this routine can wait for one another. */
    static boolean travels(FacilityDefinition facility, String routine) {
        ResourceLocation library = Optional.ofNullable(facility.routines().get(routine)).map(Routine.Use::routine)
            .orElse(null);
        return Routines.MOVE_TO.equals(library) || Routines.SCRIPT.equals(library);
    }

    /** Whether a position picked for this routine now joins or replaces what waits, instead of waiting for its turn. */
    static boolean open(DefinedFacilities.Entry entry, String routine, boolean queued) {
        return entry.route != null && travels(entry.facility, routine) && (queued || entry.route.next() >= 0);
    }

    /**
     * Sends the facility there: at once, or behind the rest of its route when {@code queued}. An order that is not
     * queued drops what waits; when the leg under way cannot be interrupted, it goes next.
     */
    List<DefinedFacilities.Problem> run(DefinedFacilities.Entry entry, String trigger, String routine,
            Map<String, Value> arguments, boolean queued) {
        Route previous = entry.route;
        boolean position = travels(entry.facility, routine)
            && Value.blockPosition(arguments.get("target")).isPresent();
        if (!position) {
            return service.begin(entry, trigger, arguments);
        }
        Leg leg = new Leg(trigger, routine, arguments);
        if (open(entry, routine, queued)
                && (queued || DefinedFacilities.busy(entry, routine, arguments, null))) {
            var problems = service.previewRun(entry.facility, routine, arguments);
            if (!problems.isEmpty()) {
                return problems;
            }
            if (!queued) {
                previous.replace(leg);
                return List.of();
            }
            return previous.add(leg).map(reason -> List.of(new DefinedFacilities.Problem("routine", reason, routine)))
                .orElse(List.of());
        }
        // A drive with its own puller finishes its run before begin returns.
        entry.route = new Route(leg);
        var problems = service.begin(entry, trigger, arguments);
        if (!problems.isEmpty()) {
            entry.route = previous;
        }
        return problems;
    }

    static void finished(DefinedFacilities.Entry entry, String trigger, boolean done) {
        Route route = entry.route;
        if (route != null && !route.sent && route.leg().trigger().equals(trigger)) {
            route.sent = true;
            if (!done) {
                entry.route = null;
            }
        }
    }

    void tick(DefinedFacilities.Entry entry, ServerLevel level) {
        Route route = entry.route;
        if (route == null) {
            return;
        }
        if (!entry.facility.switches().containsKey(route.leg().trigger())
                || !route.sent && !entry.requests.containsKey(route.leg().trigger())) {
            entry.route = null;
            return;
        }
        if (!route.sent) {
            return;
        }
        switch (travel(entry.facility, level, route.leg())) {
            case UNDERWAY -> {
            }
            case DROPPED -> entry.route = null;
            case ARRIVED -> {
                int next = route.next();
                if (next < 0 || !entry.facility.switches().containsKey(route.legs.get(next).trigger())) {
                    entry.route = null;
                    return;
                }
                Leg leg = route.legs.get(next);
                long now = level.getGameTime();
                if (route.cycleStart >= 0 && now >= route.startedAt && now - route.startedAt < LOOP_PERIOD
                        || DefinedFacilities.busy(entry, leg.routine(), leg.arguments(), null)) {
                    return;
                }
                route.current = next;
                route.sent = false;
                route.startedAt = now;
                if (!service.begin(entry, leg.trigger(), leg.arguments()).isEmpty()) {
                    entry.route = null;
                }
            }
        }
    }

    private static Signal.Travel travel(FacilityDefinition facility, ServerLevel level, Leg leg) {
        Routine.Use use = facility.routines().get(leg.routine());
        if (use == null) {
            return Signal.Travel.DROPPED;
        }
        return Routines.of(use.routine()).map(routine -> routine.travel(level, facility,
            use.resolve(facility.parameters()).arguments(leg.arguments()))).orElse(Signal.Travel.DROPPED);
    }

    /** The route as drawn; a lone script run draws its own path. */
    static DefinedFacilities.Route points(DefinedFacilities.Entry entry) {
        Route route = entry.route;
        if (route == null || route.legs.size() == 1
                && !entry.facility.routines().get(route.leg().routine()).routine().equals(Routines.MOVE_TO)) {
            return DefinedFacilities.Route.EMPTY;
        }
        return new DefinedFacilities.Route(route.legs.stream().map(Leg::cell).toList(), route.current, route.cycleStart);
    }
}
