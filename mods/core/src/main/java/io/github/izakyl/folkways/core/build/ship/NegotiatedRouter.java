package io.github.izakyl.folkways.core.build.ship;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** World-free PathFinder routing. Axes describe the actual exposed connections of a medium. */
public final class NegotiatedRouter {

    public static final int ITERATIONS = 24;
    private static final double HISTORY = 1;
    private static final double TURN = 3;

    public interface Space {
        boolean open(BlockPos cell);
        double base(BlockPos cell);
        boolean allowed(Net net, BlockPos cell, int axes);
    }

    public record Terminal(BlockPos cell, Direction face) {
        public BlockPos approach() {
            return cell.relative(face);
        }
    }

    public record Net(UUID id, String type, String firstTerminal, List<Terminal> terminals, Map<BlockPos, Integer> locked) {
        public Net {
            terminals = List.copyOf(terminals);
            locked = Map.copyOf(locked);
        }

        public Net(UUID id, String type, List<Terminal> terminals, Map<BlockPos, Integer> locked) {
            this(id, type, id.toString(), terminals, locked);
        }

        boolean shaft() {
            return type.equals("shaft");
        }
    }

    public record Failure(UUID net, String reason, Set<BlockPos> cells) {
        public Failure {
            cells = Set.copyOf(cells);
        }
    }

    public record Result(Map<UUID, Map<BlockPos, Integer>> routes, List<Failure> failures) {
    }

    private record State(BlockPos cell, Direction enter) {
    }

    private record Step(State state, double cost, long order) {
    }

    private NegotiatedRouter() {
    }

    public static int axis(Direction.Axis axis) {
        return 1 << axis.ordinal();
    }

    private static int axis(Direction direction) {
        return axis(direction.getAxis());
    }

    private static int shape(Net net, int axes) {
        return net.shaft() ? axes : 7;
    }

    private static boolean connects(int a, int b, Direction way) {
        return (a & b & axis(way)) != 0;
    }

    public static Result route(Space space, List<Net> input) {
        List<Net> nets = input.stream().sorted(Comparator.comparing(Net::type)
            .thenComparing(Net::firstTerminal).thenComparing(Net::id)).toList();
        Map<Net, Map<BlockPos, Integer>> routes = new LinkedHashMap<>();
        Set<Net> locked = new HashSet<>();
        for (Net net : nets) {
            if (connected(net) && net.locked().entrySet().stream().allMatch(e ->
                    space.open(e.getKey()) && space.allowed(net, e.getKey(), e.getValue()))) {
                routes.put(net, net.locked());
                locked.add(net);
            }
        }
        Map<BlockPos, Double> history = new HashMap<>();
        Map<Net, Set<BlockPos>> conflicts = Map.of();
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            // Give preserved routes the first half of the budget before allowing expensive rip-up.
            if (iteration == ITERATIONS / 2) {
                locked.removeAll(conflicts.keySet());
            }
            double present = Math.pow(1.35, iteration);
            for (Net net : nets) {
                if (locked.contains(net)) {
                    continue;
                }
                routes.remove(net);
                Map<BlockPos, Integer> path = tree(space, net, routes, history, present, locked);
                if (path != null) {
                    routes.put(net, path);
                }
            }
            conflicts = conflicts(routes);
            if (conflicts.isEmpty()) {
                break;
            }
            Set<BlockPos> overused = new HashSet<>();
            conflicts.values().forEach(overused::addAll);
            overused.forEach(cell -> history.merge(cell, HISTORY, Double::sum));
        }
        Map<UUID, Map<BlockPos, Integer>> success = new LinkedHashMap<>();
        List<Failure> failures = new ArrayList<>();
        for (Net net : nets) {
            if (conflicts.containsKey(net)) {
                failures.add(new Failure(net.id(), "congestion", conflicts.get(net)));
            } else if (!routes.containsKey(net)) {
                failures.add(new Failure(net.id(), "no_path", Set.of()));
            } else {
                success.put(net.id(), routes.get(net));
            }
        }
        return new Result(java.util.Collections.unmodifiableMap(success), List.copyOf(failures));
    }

    private static boolean connected(Net net) {
        var cells = net.locked();
        if (cells.isEmpty() || net.terminals().isEmpty() || net.terminals().stream().anyMatch(terminal ->
                (cells.getOrDefault(terminal.approach(), 0) & axis(terminal.face())) == 0)) {
            return false;
        }
        Set<BlockPos> seen = new HashSet<>();
        var queue = new java.util.ArrayDeque<BlockPos>();
        queue.add(net.terminals().getFirst().approach());
        while (!queue.isEmpty()) {
            BlockPos at = queue.remove();
            if (!seen.add(at)) {
                continue;
            }
            for (Direction way : Direction.values()) {
                BlockPos next = at.relative(way);
                if (connects(cells.get(at), cells.getOrDefault(next, 0), way)) {
                    queue.add(next);
                }
            }
        }
        return seen.size() == cells.size();
    }

    private static Map<Net, Set<BlockPos>> conflicts(Map<Net, Map<BlockPos, Integer>> routes) {
        Map<Net, Set<BlockPos>> conflicts = new HashMap<>();
        for (var a : routes.entrySet()) {
            for (var b : routes.entrySet()) {
                if (a.getKey().equals(b.getKey())) {
                    continue;
                }
                for (var cell : a.getValue().entrySet()) {
                    if (overuse(a.getKey(), cell.getKey(), cell.getValue(), b.getKey(), b.getValue()) > 0) {
                        conflicts.computeIfAbsent(a.getKey(), ignored -> new HashSet<>()).add(cell.getKey());
                    }
                }
            }
        }
        return conflicts;
    }

    private static int overuse(Net net, BlockPos cell, int axes, Net other, Map<BlockPos, Integer> route) {
        int count = route.containsKey(cell) ? 1 : 0;
        if (net.type().equals(other.type())) {
            for (Direction way : Direction.values()) {
                int neighbor = route.getOrDefault(cell.relative(way), 0);
                if (connects(axes, neighbor, way)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static double cost(Space space, Net net, BlockPos cell, int axes,
            Map<Net, Map<BlockPos, Integer>> routes, Map<BlockPos, Double> history, double present, Set<Net> locked) {
        int use = 0;
        for (var other : routes.entrySet()) {
            use += overuse(net, cell, axes, other.getKey(), other.getValue()) * (locked.contains(other.getKey()) ? 100 : 1);
        }
        return (space.base(cell) + history.getOrDefault(cell, 0.0)) * (1 + present * use);
    }

    private static Map<BlockPos, Integer> tree(Space space, Net net, Map<Net, Map<BlockPos, Integer>> routes,
            Map<BlockPos, Double> history, double present, Set<Net> locked) {
        if (net.terminals().size() < 2) {
            return null;
        }
        Terminal first = net.terminals().getFirst();
        Map<BlockPos, Integer> tree = new LinkedHashMap<>();
        if (!space.open(first.approach())) {
            return null;
        }
        tree.put(first.approach(), shape(net, axis(first.face())));
        for (Terminal terminal : net.terminals().subList(1, net.terminals().size())) {
            if (!branch(space, net, terminal, tree, routes, history, present, locked)) {
                return null;
            }
        }
        return java.util.Collections.unmodifiableMap(tree);
    }

    // Search from the new terminal to any existing tree cell (the reverse of a zero-cost multi-source search).
    // A shaft may join or upgrade a tree cell only when its resulting gearbox has at most two axes.
    private static boolean branch(Space space, Net net, Terminal terminal, Map<BlockPos, Integer> tree,
            Map<Net, Map<BlockPos, Integer>> routes, Map<BlockPos, Double> history, double present, Set<Net> locked) {
        State start = new State(terminal.approach(), terminal.face());
        if (!space.open(start.cell())) {
            return false;
        }
        Map<State, Double> best = new HashMap<>();
        Map<State, State> came = new HashMap<>();
        PriorityQueue<Step> queue = new PriorityQueue<>(Comparator.comparingDouble(Step::cost).thenComparingLong(Step::order));
        long order = 0;
        queue.add(new Step(start, 0, order++));
        best.put(start, 0.0);
        int visited = 0;
        while (!queue.isEmpty() && visited++ < ShipRouter.MOST_VISITED) {
            Step step = queue.poll();
            State at = step.state();
            if (step.cost() > best.get(at)) {
                continue;
            }
            Integer attached = tree.get(at.cell());
            if (attached != null) {
                int axes = attached | shape(net, axis(at.enter()));
                if ((!net.shaft() || Integer.bitCount(axes) <= 2) && space.allowed(net, at.cell(), axes)) {
                    Map<BlockPos, Integer> added = new LinkedHashMap<>();
                    added.put(at.cell(), axes);
                    State next = at;
                    for (State prev = came.get(next); prev != null; prev = came.get(next)) {
                        int used = shape(net, axis(prev.enter()) | axis(next.enter()));
                        if (added.put(prev.cell(), used) != null) {
                            return false;
                        }
                        next = prev;
                    }
                    tree.putAll(added);
                    return true;
                }
                continue;
            }
            for (Direction way : Direction.values()) {
                if (way == at.enter().getOpposite()) {
                    continue;
                }
                BlockPos next = at.cell().relative(way);
                int axes = shape(net, axis(at.enter()) | axis(way));
                if (!space.open(next) || !space.allowed(net, at.cell(), axes)) {
                    continue;
                }
                double total = step.cost() + cost(space, net, at.cell(), axes, routes, history, present, locked)
                    + (net.shaft() && at.enter().getAxis() != way.getAxis() ? TURN : 0);
                State reached = new State(next, way);
                if (total < best.getOrDefault(reached, Double.POSITIVE_INFINITY)) {
                    best.put(reached, total);
                    came.put(reached, at);
                    queue.add(new Step(reached, total, order++));
                }
            }
        }
        return false;
    }
}
