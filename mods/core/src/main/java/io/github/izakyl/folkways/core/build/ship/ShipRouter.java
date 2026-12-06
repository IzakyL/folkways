package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.build.draft.HullSocket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Finds where a connector runs inside a ship between a new module's socket and a compatible one already aboard. The
 * search is a shortest path over the ship's own cells, by what each kind of connector can do: a corridor walks
 * level or one step up or down with headroom, a shaft runs straight and turns through a gearbox, and a redstone line
 * keeps to one level, away from any other live redstone so nothing else feeds or reads it.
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

        /** A block that sends or reads redstone, which a new line must not touch. */
        default boolean live(BlockPos at) {
            return false;
        }
    }

    public enum Mode {
        WALK, SHAFT, REDSTONE;

        public static Optional<Mode> of(String type) {
            return switch (type) {
                case HullSocket.WALK -> Optional.of(WALK);
                case HullSocket.SHAFT -> Optional.of(SHAFT);
                case HullSocket.REDSTONE, HullSocket.CONTROL -> Optional.of(REDSTONE);
                default -> Optional.empty();
            };
        }
    }

    /**
     * The cells a connector takes, from the first socket's approach to the second's; empty when the two sockets
     * already meet.
     */
    public record Route(Mode mode, HullSocket from, HullSocket to, List<BlockPos> cells) {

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

    /** Whether two sockets already meet, each standing where the other's connector would begin. */
    public static boolean meet(HullSocket a, HullSocket b) {
        return HullSocket.compatible(a.type(), b.type()) && a.approach().equals(b.cell())
            && b.approach().equals(a.cell());
    }

    /** The cheapest connector from {@code from} to any compatible socket among {@code targets}. */
    public static Optional<Route> route(Space space, HullSocket from, List<HullSocket> targets) {
        Optional<Mode> found = Mode.of(from.type());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Mode mode = found.get();
        List<HullSocket> wanted = targets.stream().filter(target -> HullSocket.compatible(from.type(), target.type())
            && !target.cell().equals(from.cell())).toList();
        for (HullSocket target : wanted) {
            if (meet(from, target)) {
                return Optional.of(new Route(mode, from, target, List.of()));
            }
        }
        Map<BlockPos, List<HullSocket>> goals = new HashMap<>();
        wanted.forEach(target -> goals.computeIfAbsent(target.approach(), at -> new ArrayList<>()).add(target));
        if (goals.isEmpty()) {
            return Optional.empty();
        }
        List<BlockPos> ends = new ArrayList<>(wanted.stream().map(HullSocket::cell).toList());
        ends.add(from.cell());
        State start = new State(from.approach(), from.facing());
        if (!enterable(space, mode, start.cell(), ends)) {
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
            for (HullSocket target : goals.getOrDefault(at.cell(), List.of())) {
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
                    double cost = cost(space, mode, at, way, rise, next, ends);
                    if (cost < 0) {
                        continue;
                    }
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

    private static boolean enterable(Space space, Mode mode, BlockPos cell, List<BlockPos> ends) {
        return switch (mode) {
            case WALK -> space.open(cell) && space.open(cell.above());
            case SHAFT -> space.open(cell);
            case REDSTONE -> space.open(cell) && (space.open(cell.below()) || space.solid(cell.below()))
                && quiet(space, cell, ends);
        };
    }

    // How much a move costs, or below zero when it cannot be made.
    private static double cost(Space space, Mode mode, State at, Direction way, int rise, BlockPos next,
            List<BlockPos> ends) {
        boolean turn = way != at.heading();
        switch (mode) {
            case WALK -> {
                if (!space.open(next) || !space.open(next.above())) {
                    return -1;
                }
                if (rise > 0) {
                    // The stair goes under the new cell; the walker's head needs room on the way up.
                    BlockPos stair = next.below();
                    if (!space.open(at.cell().above(2)) || !(space.open(stair) || space.solid(stair))) {
                        return -1;
                    }
                    return 2.5;
                }
                if (rise < 0) {
                    return space.open(next.above(2)) ? 2.5 : -1;
                }
                // Walking an existing deck costs less than laying a new floor.
                return space.solid(next.below()) ? 1 : 1.5;
            }
            case SHAFT -> {
                return space.open(next) ? 1 + (turn ? 3 : 0) : -1;
            }
            default -> {
                return enterable(space, mode, next, ends) ? 1 + (turn ? 0.5 : 0) : -1;
            }
        }
    }

    // A redstone line may touch no live block but the two it joins.
    private static boolean quiet(Space space, BlockPos cell, List<BlockPos> ends) {
        for (Direction side : Direction.values()) {
            BlockPos next = cell.relative(side);
            if (space.live(next) && !ends.contains(next)) {
                return false;
            }
        }
        return true;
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
