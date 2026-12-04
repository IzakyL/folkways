package io.github.izakyl.folkways.core.facility.api.linkage;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Read-only graph traversal. Each port is visited with the transfer from its terminal. */
public final class Linkage {
    public enum Reason {
        UNKNOWN_ELEMENT, UNKNOWN_SIGNAL_SOURCE, LOOP, UNLOADED, CROSSES_REALM, UNKNOWN_MERGE, UNPOWERED_KINETIC_INPUT
    }

    public enum Effect {
        rpm_scale, redstone, pulse, wheel_brake, wheel_steer_left, wheel_steer_right
    }

    public enum Merge {
        MAX, UNKNOWN
    }

    /** A redstone output port. Delay is in game ticks; the table describes steady state. */
    public record Port(BlockPos position, int[] transfer, int delayTicks) {
        public Port {
            position = position.immutable();
            if (transfer.length != 16 || Arrays.stream(transfer).anyMatch(strength -> strength < 0 || strength > 15)
                    || delayTicks < 0) {
                throw new IllegalArgumentException("Invalid redstone transfer");
            }
            transfer = transfer.clone();
        }

        @Override
        public int[] transfer() {
            return transfer.clone();
        }


        public Port(BlockPos position, double[] transfer) {
            this(position, Tables.redstone(transfer), 0);
        }

        public Port(BlockPos position, double[] transfer, int delayTicks) {
            this(position, Tables.redstone(transfer), delayTicks);
        }
    }

    public record Sink(BlockPos position, Effect effect, double[] transfer) {
        public Sink {
            position = position.immutable();
            if (transfer.length != 16 || Arrays.stream(transfer).anyMatch(value -> !Double.isFinite(value))) {
                throw new IllegalArgumentException("Invalid effect transfer");
            }
            transfer = transfer.clone();
        }

        @Override
        public double[] transfer() {
            return transfer.clone();
        }
    }

    public record Problem(BlockPos position, Reason reason) {
    }

    /** Potential signal sources are input ports which must be accounted for by a terminal-driven route. */
    public record Element(List<Port> outputs, List<Sink> sinks, List<Problem> problems, Merge merge,
                          List<BlockPos> inputs) {
        public Element {
            outputs = List.copyOf(outputs);
            sinks = List.copyOf(sinks);
            problems = List.copyOf(problems);
            inputs = List.copyOf(inputs);
        }

        public Element(List<Port> outputs, List<Sink> sinks, List<Problem> problems, Merge merge) {
            this(outputs, sinks, problems, merge, List.of());
        }

        public Element(List<Port> outputs, List<Sink> sinks, List<Problem> problems) {
            this(outputs, sinks, problems, Merge.MAX);
        }

        public static Element empty() {
            return new Element(List.of(), List.of(), List.of());
        }

        public static Element sink(BlockPos position, Effect effect) {
            return new Element(List.of(), List.of(new Sink(position, effect, Tables.identity())), List.of());
        }
    }

    @FunctionalInterface
    public interface Grid {
        Element element(BlockPos position, BlockPos incoming);

        default WorldPos locate(WorldPos realm, BlockPos position) {
            return realm.at(position);
        }
    }

    /** Row-major table, with one axis per terminal (16 entries per axis). */
    public record Mapping(List<WorldPos> terminals, WorldPos effector, Effect effect, double[] table) {
        public Mapping {
            terminals = List.copyOf(terminals);
            table = table.clone();
        }

        @Override
        public double[] table() {
            return table.clone();
        }
    }

    public record Rejection(List<WorldPos> terminals, WorldPos position, Reason reason) {
        public Rejection {
            terminals = List.copyOf(terminals);
        }
    }

    public record Result(List<Mapping> accepted, List<Rejection> rejected) {
        public Result {
            accepted = List.copyOf(accepted);
            rejected = List.copyOf(rejected);
        }

        /** A throttle is unambiguous only if every effect has the same normalized response. */
        public Optional<double[]> throttle(WorldPos terminal) {
            if (rejected.stream().anyMatch(rejection -> rejection.reason != Reason.UNPOWERED_KINETIC_INPUT
                    && rejection.terminals.contains(terminal))) {
                return Optional.empty();
            }
            double[] reference = null;
            for (Mapping mapping : accepted) {
                if (!mapping.terminals.contains(terminal)) {
                    continue;
                }
                double[] table = mapping.table;
                if (mapping.terminals.size() != 1 || !Tables.monotone(table) || table[0] == table[15]) {
                    return Optional.empty();
                }
                if (reference == null) {
                    reference = table;
                } else {
                    for (int i = 0; i < 16; i++) {
                        if (Math.abs(Tables.normalized(reference, i) - Tables.normalized(table, i)) > 1e-9) {
                            return Optional.empty();
                        }
                    }
                }
            }
            return reference == null ? Optional.empty() : Optional.of(reference.clone());
        }
    }

    private record Target(BlockPos position, Effect effect) {
    }

    private record Path(BlockPos root, BlockPos element, double[] input, double[] effect, Merge merge) {
    }

    private final Grid grid;
    private final WorldPos realm;
    private final Map<Target, List<Path>> paths = new LinkedHashMap<>();
    private final List<Rejection> rejected = new ArrayList<>();
    private final Map<BlockPos, Set<BlockPos>> visits = new LinkedHashMap<>();
    private final Map<BlockPos, Set<BlockPos>> unknownMerges = new LinkedHashMap<>();
    private final Map<BlockPos, Set<BlockPos>> actualInputs = new LinkedHashMap<>();
    private final Map<BlockPos, Set<BlockPos>> requiredInputs = new LinkedHashMap<>();

    private Linkage(Grid grid, WorldPos realm) {
        this.grid = grid;
        this.realm = realm;
    }

    public static Result analyze(ServerLevel level, List<BlockPos> terminals) {
        if (terminals.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        WorldGrid grid = new WorldGrid(level, terminals);
        return analyze(grid, WorldPos.of(level, terminals.getFirst()), terminals.stream().map(grid::local).toList());
    }

    public static Result analyze(Grid grid, WorldPos realm, List<BlockPos> terminals) {
        Linkage analysis = new Linkage(grid, realm);
        for (BlockPos terminal : terminals) {
            analysis.walk(terminal, terminal, null, Tables.identity(), new LinkedHashSet<>());
        }
        return analysis.finish();
    }

    private void reject(List<BlockPos> roots, BlockPos position, Reason reason) {
        var rejection = new Rejection(roots.stream().map(root -> grid.locate(realm, root)).toList(),
            grid.locate(realm, position), reason);
        if (!rejected.contains(rejection)) {
            rejected.add(rejection);
        }
    }

    private void walk(BlockPos root, BlockPos position, BlockPos incoming, double[] table, Set<BlockPos> path) {
        if (!path.add(position)) {
            reject(List.of(root), position, Reason.LOOP);
            return;
        }
        Element element = grid.element(position, incoming);
        visits.computeIfAbsent(position, ignored -> new LinkedHashSet<>()).add(root);
        if (incoming != null) {
            actualInputs.computeIfAbsent(position, ignored -> new LinkedHashSet<>()).add(incoming);
        }
        requiredInputs.computeIfAbsent(position, ignored -> new LinkedHashSet<>()).addAll(element.inputs);
        if (element.merge == Merge.UNKNOWN && incoming != null) {
            unknownMerges.computeIfAbsent(position, ignored -> new LinkedHashSet<>()).add(incoming);
        }
        for (Problem problem : element.problems) {
            reject(List.of(root), problem.position, problem.reason);
        }
        for (Sink sink : element.sinks) {
            var target = new Target(sink.position, sink.effect);
            paths.computeIfAbsent(target, ignored -> new ArrayList<>())
                .add(new Path(root, position, table, sink.transfer, element.merge));
        }
        for (Port port : element.outputs) {
            walk(root, port.position, position, Tables.compose(table, port.transfer), path);
        }
        path.remove(position);
    }

    private Result finish() {
        List<Mapping> accepted = new ArrayList<>();
        unknownMerges.forEach((position, inputs) -> {
            if (inputs.size() > 1) {
                reject(List.copyOf(visits.get(position)), position, Reason.UNKNOWN_MERGE);
            }
        });
        requiredInputs.forEach((position, inputs) -> {
            for (BlockPos source : inputs) {
                if (!actualInputs.getOrDefault(position, Set.of()).contains(source)) {
                    reject(List.copyOf(visits.get(position)), source, Reason.UNKNOWN_SIGNAL_SOURCE);
                }
            }
        });
        paths.forEach((target, routes) -> {
            Map<BlockPos, double[]> byRoot = new LinkedHashMap<>();
            List<BlockPos> roots = routes.stream().map(Path::root).distinct().toList();
            boolean sameEffect = routes.stream().allMatch(route ->
                Arrays.equals(route.effect, routes.getFirst().effect));
            boolean sharedKinetics = target.effect == Effect.rpm_scale
                && routes.stream().map(Path::element).distinct().count() > 1;
            if (routes.size() > 1 && (!sameEffect || sharedKinetics
                    || routes.stream().anyMatch(route -> route.merge == Merge.UNKNOWN)) || roots.size() > 2) {
                reject(roots, target.position, Reason.UNKNOWN_MERGE);
                return;
            }
            for (Path route : routes) {
                byRoot.merge(route.root, route.input, (a, b) -> Tables.of(i -> Math.max(a[i], b[i])));
            }
            double[] effect = routes.getFirst().effect;
            double[] table = Tables.compose(byRoot.get(roots.getFirst()), effect);
            if (roots.size() == 2) {
                double[] first = byRoot.get(roots.getFirst());
                double[] second = byRoot.get(roots.getLast());
                table = new double[256];
                for (int i = 0; i < 16; i++) {
                    for (int j = 0; j < 16; j++) {
                        table[i * 16 + j] = effect[(int) Math.max(first[i], second[j])];
                    }
                }
            }
            accepted.add(new Mapping(roots.stream().map(root -> grid.locate(realm, root)).toList(), grid.locate(realm, target.position),
                target.effect, table));
        });
        // An unknown input or merge invalidates all relations sharing that signal.
        accepted.removeIf(mapping -> rejected.stream().anyMatch(rejection ->
            (rejection.reason == Reason.UNKNOWN_MERGE || rejection.reason == Reason.UNKNOWN_SIGNAL_SOURCE
                || rejection.reason == Reason.LOOP) && rejection.terminals.stream().anyMatch(mapping.terminals::contains)));
        return new Result(List.copyOf(accepted), List.copyOf(rejected));
    }
}
