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
    private static final double REVERSE = 1;

    public interface Space {
        boolean open(BlockPos cell);
        double base(BlockPos cell);
        boolean allowed(Net net, BlockPos cell, int axes);
    }

    public record Terminal(BlockPos cell, Direction face, RoomPort.Spin spin) {
        public Terminal(BlockPos cell, Direction face) {
            this(cell, face, RoomPort.Spin.ANY);
        }

        int sign() {
            return spin.sign(face);
        }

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

    private record State(BlockPos cell, Direction enter, int spin) {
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

    /** Create RotationPropagator#getAxisModifier: gearbox input and output are outward faces. */
    static int spinThrough(int spin, Direction input, Direction output, int shape) {
        if (Integer.bitCount(shape) != 2 || input == output) {
            return spin;
        }
        if (input.getAxis() == output.getAxis()) {
            return -spin;
        }
        return input.getAxisDirection() == output.getAxisDirection() ? -spin : spin;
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
        return seen.size() == cells.size() && (!net.shaft() || spins(net.terminals(), cells));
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
        if (!space.open(first.approach())) {
            return null;
        }
        List<Terminal> pending = new ArrayList<>(net.terminals().subList(1, net.terminals().size()));
        Set<List<Terminal>> tried = new HashSet<>();
        // A later branch can require a junction that would change the spin of an established trunk.
        // Try that terminal earlier rather than changing the spin of a completed branch.
        while (tried.add(List.copyOf(pending))) {
            Map<BlockPos, Integer> tree = new LinkedHashMap<>();
            tree.put(first.approach(), shape(net, axis(first.face())));
            List<Terminal> connected = new ArrayList<>();
            connected.add(first);
            Terminal failed = null;
            for (Terminal terminal : pending) {
                connected.add(terminal);
                if (!branch(space, net, terminal, connected, tree, routes, history, present, locked)) {
                    failed = terminal;
                    break;
                }
            }
            if (failed == null) {
                return java.util.Collections.unmodifiableMap(tree);
            }
            if (!net.shaft() || failed.equals(pending.getFirst()) || tried.size() >= pending.size()) {
                break;
            }
            pending.remove(failed);
            pending.addFirst(failed);
        }
        return null;
    }

    private static List<Integer> shapes(Net net, int axes) {
        List<Integer> result = new ArrayList<>();
        result.add(axes);
        if (net.shaft() && Integer.bitCount(axes) == 1) {
            for (Direction.Axis extra : Direction.Axis.values()) {
                int gearbox = axes | axis(extra);
                if (gearbox != axes) {
                    result.add(gearbox);
                }
            }
        }
        return result;
    }

    private record Feed(BlockPos at, Direction face, int spin) {
    }

    private static boolean spins(List<Terminal> terminals, Map<BlockPos, Integer> cells) {
        if (terminals.stream().noneMatch(terminal -> terminal.sign() != 0)) {
            return true;
        }
        Terminal root = terminals.stream().filter(terminal -> terminal.sign() != 0).findFirst().orElseThrow();
        Map<BlockPos, Feed> seen = new HashMap<>();
        var queue = new java.util.ArrayDeque<Feed>();
        queue.add(new Feed(root.approach(), root.face().getOpposite(), root.sign()));
        while (!queue.isEmpty()) {
            Feed feed = queue.remove();
            int shape = cells.getOrDefault(feed.at(), 0);
            if ((shape & axis(feed.face())) == 0) {
                return false;
            }
            Feed previous = seen.putIfAbsent(feed.at(), feed);
            if (previous != null) {
                if (spinThrough(previous.spin(), previous.face(), feed.face(), shape) != feed.spin()) {
                    return false;
                }
                continue;
            }
            for (Terminal terminal : terminals) {
                Direction face = terminal.face().getOpposite();
                if (terminal.approach().equals(feed.at()) && ((shape & axis(face)) == 0
                        || terminal.sign() != 0 && terminal.sign() != spinThrough(feed.spin(), feed.face(), face, shape))) {
                    return false;
                }
            }
            for (Direction way : Direction.values()) {
                BlockPos next = feed.at().relative(way);
                if (way != feed.face() && connects(shape, cells.getOrDefault(next, 0), way)) {
                    queue.add(new Feed(next, way.getOpposite(), spinThrough(feed.spin(), feed.face(), way, shape)));
                }
            }
        }
        return terminals.stream().allMatch(terminal -> seen.containsKey(terminal.approach()));
    }

    // Search from the new terminal to any existing tree cell (the reverse of a zero-cost multi-source search).
    // A shaft may join or upgrade a tree cell only when its resulting gearbox has at most two axes.
    private static boolean branch(Space space, Net net, Terminal terminal, List<Terminal> connected, Map<BlockPos, Integer> tree,
            Map<Net, Map<BlockPos, Integer>> routes, Map<BlockPos, Double> history, double present, Set<Net> locked) {
        if (!space.open(terminal.approach())) {
            return false;
        }
        Map<State, Double> best = new HashMap<>();
        Map<State, State> came = new HashMap<>();
        Map<State, Integer> placed = new HashMap<>();
        PriorityQueue<Step> queue = new PriorityQueue<>(Comparator.comparingDouble(Step::cost).thenComparingLong(Step::order));
        long order = 0;
        for (int spin : !net.shaft() ? new int[]{0} : terminal.sign() == 0 ? new int[]{1, -1} : new int[]{terminal.sign()}) {
            State start = new State(terminal.approach(), terminal.face(), spin);
            queue.add(new Step(start, 0, order++));
            best.put(start, 0.0);
        }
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
                if (net.shaft() && Integer.bitCount(axes) > 2) {
                    continue;
                }
                for (int used : shapes(net, axes)) {
                    if (!space.allowed(net, at.cell(), used)) {
                        continue;
                    }
                    Map<BlockPos, Integer> added = new LinkedHashMap<>();
                    added.put(at.cell(), used);
                    State next = at;
                    boolean loop = false;
                    for (State prev = came.get(next); prev != null; prev = came.get(next)) {
                        if (added.put(prev.cell(), placed.get(next)) != null) {
                            loop = true;
                            break;
                        }
                        next = prev;
                    }
                    if (loop) {
                        continue;
                    }
                    Map<BlockPos, Integer> candidate = new LinkedHashMap<>(tree);
                    candidate.putAll(added);
                    if (!net.shaft() || spins(connected, candidate)) {
                        tree.putAll(added);
                        return true;
                    }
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
                for (int used : shapes(net, axes)) {
                    if (!space.allowed(net, at.cell(), used)) {
                        continue;
                    }
                    double total = step.cost() + cost(space, net, at.cell(), used, routes, history, present, locked)
                        + (net.shaft() && Integer.bitCount(used) == 2
                            ? at.enter().getAxis() == way.getAxis() ? REVERSE : TURN : 0);
                    int output = net.shaft() ? spinThrough(at.spin(), at.enter().getOpposite(), way, used) : 0;
                    State reached = new State(next, way, output);
                    if (total < best.getOrDefault(reached, Double.POSITIVE_INFINITY)) {
                        best.put(reached, total);
                        came.put(reached, at);
                        placed.put(reached, used);
                        queue.add(new Step(reached, total, order++));
                    }
                }
            }
        }
        return false;
    }
}
