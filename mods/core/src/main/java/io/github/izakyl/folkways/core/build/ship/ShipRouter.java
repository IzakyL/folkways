package io.github.izakyl.folkways.core.build.ship;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Finds where a connector can run between two room ports through the allowed space. A corridor walks
 * level or one step up or down with headroom, and a shaft runs straight and turns through a gearbox.
 */
public final class ShipRouter {

    /** Past this many cells looked at, a search gives up. */
    public static final int MOST_VISITED = 1 << 16;

    /** What the router may read of the ship. */
    public interface Space {
        /** Empty, and free for a connector to take. */
        boolean open(BlockPos at);

        /** A block a connector can stand or rest on. */
        boolean solid(BlockPos at);
    }

    /** A route starts just outside a port's cell. It does not discover endpoints from the world. */
    public record Endpoint(BlockPos cell, Direction facing, String type) {
        public static final String WALK = "walk";
        public static final String SHAFT = "shaft";

        public Endpoint {
            cell = cell.immutable();
        }

        public BlockPos approach() {
            return cell.relative(facing);
        }

        public static boolean compatible(String a, String b) {
            return (a.equals(WALK) || a.equals(SHAFT)) && a.equals(b);
        }
    }

    public enum Mode {
        WALK, SHAFT;

        public static Optional<Mode> of(String type) {
            return switch (type) {
                case Endpoint.WALK -> Optional.of(WALK);
                case Endpoint.SHAFT -> Optional.of(SHAFT);
                default -> Optional.empty();
            };
        }
    }

    /**
     * The cells a connector takes, from the first port's approach to the second's; empty when the two ports
     * already meet.
     */
    public record Route(Mode mode, Endpoint from, Endpoint to, List<BlockPos> cells) {

        public Route {
            cells = List.copyOf(cells);
        }

        public boolean meets() {
            return cells.isEmpty();
        }
    }

    private record State(BlockPos cell, Direction heading) {
    }

    private record Step(State state, double cost) {
    }

    private ShipRouter() {
    }

    /** Whether two ports already meet, each standing where the other's connector would begin. */
    public static boolean meet(Endpoint a, Endpoint b) {
        return Endpoint.compatible(a.type(), b.type()) && a.approach().equals(b.cell())
            && b.approach().equals(a.cell());
    }

    /** The cheapest connector from {@code from} to any compatible port among {@code targets}. */
    public static Optional<Route> route(Space space, Endpoint from, List<Endpoint> targets) {
        return route(space, from, targets, ignored -> 1.0);
    }

    /** Single-net search with a caller-supplied positive multiplier for each occupied cell. */
    public static Optional<Route> route(Space space, Endpoint from, List<Endpoint> targets,
            ToDoubleFunction<BlockPos> cellCost) {
        Optional<Mode> found = Mode.of(from.type());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Mode mode = found.get();
        List<Endpoint> wanted = targets.stream().filter(target -> Endpoint.compatible(from.type(), target.type())
            && !target.cell().equals(from.cell())).toList();
        for (Endpoint target : wanted) {
            if (meet(from, target)) {
                return Optional.of(new Route(mode, from, target, List.of()));
            }
        }
        Map<BlockPos, List<Endpoint>> goals = new HashMap<>();
        wanted.forEach(target -> goals.computeIfAbsent(target.approach(), at -> new ArrayList<>()).add(target));
        if (goals.isEmpty()) {
            return Optional.empty();
        }
        State start = new State(from.approach(), from.facing());
        if (!enterable(space, mode, start.cell())) {
            return Optional.empty();
        }
        Map<State, Double> best = new HashMap<>();
        Map<State, State> came = new HashMap<>();
        PriorityQueue<Step> frontier = new PriorityQueue<>((a, b) -> Double.compare(a.cost(), b.cost()));
        best.put(start, 0.0);
        frontier.add(new Step(start, 0.0));
        int visited = 0;
        while (!frontier.isEmpty() && visited++ < MOST_VISITED) {
            Step step = frontier.poll();
            State at = step.state();
            if (step.cost() > best.getOrDefault(at, Double.MAX_VALUE)) {
                continue;
            }
            for (Endpoint target : goals.getOrDefault(at.cell(), List.of())) {
                if (mode == Mode.WALK || at.heading() == target.facing().getOpposite()) {
                    return Optional.of(new Route(mode, from, target, cells(came, at)));
                }
            }
            for (Direction way : moves(mode)) {
                if (way == at.heading().getOpposite() && mode != Mode.WALK) {
                    continue;
                }
                for (int rise : mode == Mode.WALK ? new int[] {0, 1, -1} : new int[] {0}) {
                    BlockPos next = at.cell().relative(way).above(rise);
                    double cost = cost(space, mode, at, way, rise, next);
                    if (cost < 0) {
                        continue;
                    }
                    double multiplier = cellCost.applyAsDouble(next);
                    if (!Double.isFinite(multiplier) || multiplier <= 0) {
                        continue;
                    }
                    cost *= multiplier;
                    State reached = new State(next, way);
                    double total = step.cost() + cost;
                    if (total < best.getOrDefault(reached, Double.MAX_VALUE)) {
                        best.put(reached, total);
                        came.put(reached, at);
                        frontier.add(new Step(reached, total));
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static Direction[] moves(Mode mode) {
        return mode == Mode.SHAFT ? Direction.values() : Direction.Plane.HORIZONTAL.stream().toArray(Direction[]::new);
    }

    private static boolean enterable(Space space, Mode mode, BlockPos cell) {
        return switch (mode) {
            case WALK -> space.open(cell) && space.open(cell.above());
            case SHAFT -> space.open(cell);
        };
    }

    // How much a move costs, or below zero when it cannot be made.
    private static double cost(Space space, Mode mode, State at, Direction way, int rise, BlockPos next) {
        boolean turn = way != at.heading();
        return switch (mode) {
            case WALK -> {
                if (!space.open(next) || !space.open(next.above())) {
                    yield -1;
                }
                if (rise > 0) {
                    // The stair goes under the new cell; the walker's head needs room on the way up.
                    BlockPos stair = next.below();
                    if (!space.open(at.cell().above(2)) || !(space.open(stair) || space.solid(stair))) {
                        yield -1;
                    }
                    yield 2.5;
                }
                if (rise < 0) {
                    yield space.open(next.above(2)) ? 2.5 : -1;
                }
                // Walking an existing deck costs less than laying a new floor.
                yield space.solid(next.below()) ? 1 : 1.5;
            }
            case SHAFT -> {
                yield space.open(next) ? 1 + (turn ? 3 : 0) : -1;
            }
        };
    }

    private static List<BlockPos> cells(Map<State, State> came, State end) {
        List<BlockPos> path = new ArrayList<>();
        for (State at = end; at != null; at = came.get(at)) {
            path.add(at.cell());
        }
        Collections.reverse(path);
        return path;
    }
}
