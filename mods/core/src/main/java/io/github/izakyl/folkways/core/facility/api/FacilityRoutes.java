package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Places a facility is sent to one after another. Any manual routine that takes a picked position can be queued: the
 * next leg starts once the run of the last one is over and, for a drive that travels on after taking its order, once
 * the drive has {@linkplain Signal#travel arrived}. A leg that fails, or whose order something else replaced, ends the
 * route. Routes live only in memory.
 */
final class FacilityRoutes {
    /** The most places waiting behind the one it is on its way to. */
    static final int MAX_WAITING = 15;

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
        private Leg current;
        // Its run is over; the drive may still be on its way.
        private boolean sent;
        private final Deque<Leg> waiting = new ArrayDeque<>();

        private Route(Leg first) {
            current = first;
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
        return entry.route != null && travels(entry.facility, routine) && (queued || !entry.route.waiting.isEmpty());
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
            if (queued && previous.waiting.size() >= MAX_WAITING) {
                return List.of(new DefinedFacilities.Problem("routine", "queue_full", routine));
            }
            var problems = service.previewRun(entry.facility, routine, arguments);
            if (problems.isEmpty()) {
                if (!queued) {
                    previous.waiting.clear();
                }
                previous.waiting.add(leg);
            }
            return problems;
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
        if (route != null && !route.sent && route.current.trigger().equals(trigger)) {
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
        if (!entry.facility.switches().containsKey(route.current.trigger())
                || !route.sent && !entry.requests.containsKey(route.current.trigger())) {
            entry.route = null;
            return;
        }
        if (!route.sent) {
            return;
        }
        switch (travel(entry.facility, level, route.current)) {
            case UNDERWAY -> {
            }
            case DROPPED -> entry.route = null;
            case ARRIVED -> {
                Leg next = route.waiting.peek();
                if (next == null || !entry.facility.switches().containsKey(next.trigger())) {
                    entry.route = null;
                } else if (!DefinedFacilities.busy(entry, next.routine(), next.arguments(), null)) {
                    route.waiting.remove();
                    route.current = next;
                    route.sent = false;
                    if (!service.begin(entry, next.trigger(), next.arguments()).isEmpty()) {
                        entry.route = null;
                    }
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

    /** Where it is going and where it goes after that; a script that is not queued behind draws its own path. */
    static List<BlockPos> points(DefinedFacilities.Entry entry) {
        Route route = entry.route;
        if (route == null || route.waiting.isEmpty()
                && !entry.facility.routines().get(route.current.routine()).routine().equals(Routines.MOVE_TO)) {
            return List.of();
        }
        List<BlockPos> points = new ArrayList<>();
        points.add(route.current.cell());
        route.waiting.forEach(leg -> points.add(leg.cell()));
        return points;
    }
}
