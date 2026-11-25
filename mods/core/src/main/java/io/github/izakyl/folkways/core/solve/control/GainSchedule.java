package io.github.izakyl.folkways.core.solve.control;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Offline gains on the trim grid. A solved policy is not a flight certificate until every check admits it. */
final class GainSchedule {
    private static final Logger LOGGER = LoggerFactory.getLogger(GainSchedule.class);

    enum State { UNSOLVED, SOLVED, ADMITTED }

    enum Reason {
        NONE, TRIM, TRIM_FAILED, TRIM_NO_SEED, AUTHORITY, BRYSON, RICCATI, OFFSET_FREE, OBSERVER, SUPERPOSITION,
        CONTRACTION, OUTPUT,
        RESERVE, RESERVE_UNCONVERGED, NEIGHBOUR
    }

    record Node(State state, Reason reason, double[][] k, double[][] l, double[][] f, double[] delta, double[] sigma,
                double moment, double rho, double[] mu) {
    }

    record Sample(boolean admitted, double[][] k, double[][] l, double[][] f, double[] delta, double[] sigma,
                  double moment, double rho, double[] mu) {
        double expansion(double eta) {
            return eta >= 0 && eta * moment < 1 ? 1 / (1 - eta * moment) : Double.POSITIVE_INFINITY;
        }
    }

    private final double[][] axes;
    private final int controls;
    private final int states;
    private final int layout;
    private final String data;
    private transient volatile Node[] nodes;

    private GainSchedule(double[][] axes, int controls, int states, int layout, Node[] nodes) {
        this.axes = Linear.copy(axes);
        this.controls = controls;
        this.states = states;
        this.layout = layout;
        this.nodes = nodes.clone();
        data = encode(nodes, controls, states);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof GainSchedule value && controls == value.controls && states == value.states
            && layout == value.layout && Arrays.deepEquals(axes, value.axes) && data.equals(value.data);
    }

    @Override
    public int hashCode() {
        return Objects.hash(controls, states, layout, Arrays.deepHashCode(axes), data);
    }

    /** Storage-only fixtures may have no structured trim grid. Such a table cannot admit a demand. */
    static GainSchedule empty(int controls) {
        return new GainSchedule(new double[][] {{0}, {0}, {0}, {0}}, controls, 0, 0,
            new Node[] {unsolved(Reason.TRIM)});
    }

    private static Node unsolved(Reason reason) {
        return new Node(State.UNSOLVED, reason, null, null, null, null, null, 0, 0, new double[TrimGrid.AXES]);
    }

    private Node[] nodes() {
        var value = nodes;
        if (value == null) {
            value = decode(data, size(), states, controls);
            nodes = value;
        }
        return value;
    }

    int size() {
        return Arrays.stream(axes).mapToInt(axis -> axis.length).reduce(1, (left, right) -> left * right);
    }

    /** Exact vertices are certified; tensor blends remain unavailable until whole-cell bounds are certified. */
    Sample sample(double... demand) {
        if (demand.length != TrimGrid.AXES) {
            throw new IllegalArgumentException("Incorrect scheduling coordinates");
        }
        int[] base = new int[demand.length];
        double[] weight = new double[demand.length];
        for (int axis = 0; axis < demand.length; axis++) {
            double[] values = axes[axis];
            if (!Double.isFinite(demand[axis]) || demand[axis] < values[0]
                    || demand[axis] > values[values.length - 1]) {
                return null;
            }
            while (base[axis] < values.length - 2 && demand[axis] >= values[base[axis] + 1]) {
                base[axis]++;
            }
            double t = values.length == 1 ? 0 : (demand[axis] - values[base[axis]])
                / (values[base[axis] + 1] - values[base[axis]]);
            weight[axis] = t * t * t * (10 - 15 * t + 6 * t * t);
        }
        double[][] k = new double[controls][states];
        double[][] l = new double[states + Linearization.LAYOUT.disturbances()][states];
        double[][] f = new double[controls][Linearization.LAYOUT.disturbances()];
        double[] delta = new double[controls];
        double[] sigma = new double[9]; // Three position, velocity and attitude outputs.
        double[] mu = new double[demand.length];
        double moment = 0;
        double rho = 0;
        int contributors = 0;
        for (int corner = 0; corner < (1 << demand.length); corner++) {
            double w = 1;
            int node = 0;
            for (int axis = 0; axis < demand.length; axis++) {
                int side = (corner >> axis) & 1;
                w *= side == 0 ? 1 - weight[axis] : weight[axis];
                node = node * axes[axis].length + Math.min(base[axis] + side, axes[axis].length - 1);
            }
            if (w == 0) {
                continue;
            }
            contributors++;
            var value = nodes()[node];
            if (value.state() != State.ADMITTED) {
                return new Sample(false, k, l, f, delta, sigma, moment, rho, mu);
            }
            blend(k, value.k(), w);
            blend(l, value.l(), w);
            blend(f, value.f(), w);
            for (int input = 0; input < delta.length; input++) {
                delta[input] = Math.max(delta[input], value.delta()[input]);
            }
            for (int output = 0; output < sigma.length; output++) {
                sigma[output] = Math.max(sigma[output], value.sigma()[output]);
            }
            // Retain vertex bounds for diagnostics; a blend does not inherit vertex certificates.
            moment = Math.max(moment, value.moment());
            rho = Math.max(rho, value.rho());
            for (int axis = 0; axis < mu.length; axis++) {
                mu[axis] = Math.max(mu[axis], value.mu()[axis]);
            }
        }
        return new Sample(contributors == 1, k, l, f, delta, sigma, moment, rho, mu);
    }

    private static void blend(double[] target, double[] source, double weight) {
        for (int index = 0; index < target.length; index++) {
            target[index] += weight * source[index];
        }
    }

    private static void blend(double[][] target, double[][] source, double weight) {
        for (int row = 0; row < target.length; row++) {
            blend(target[row], source[row], weight);
        }
    }

    void validate(CraftModel model, TrimGrid grid) {
        if (controls != model.points().size() || grid != null && !Arrays.deepEquals(axes, grid.axes())
                || states < 0 || states > 0 && layout != layout(model) || axes.length != TrimGrid.AXES) {
            throw new IllegalArgumentException("Inconsistent gain schedule");
        }
        for (double[] axis : axes) {
            if (axis.length == 0) {
                throw new IllegalArgumentException("Empty scheduling axis");
            }
            for (int index = 0; index < axis.length; index++) {
                if (!Double.isFinite(axis[index]) || index > 0 && axis[index] <= axis[index - 1]) {
                    throw new IllegalArgumentException("Invalid scheduling axis");
                }
            }
        }
        for (var node : nodes()) {
            if (node.state() != State.UNSOLVED && (node.k().length != controls || node.k()[0].length != states
                    || node.l().length != states + Linearization.LAYOUT.disturbances()
                    || node.l()[0].length != states || node.f().length != controls
                    || node.f()[0].length != Linearization.LAYOUT.disturbances() || node.delta().length != controls
                    || node.sigma().length != 9
                    || node.mu().length != TrimGrid.AXES || !Double.isFinite(node.moment())
                    || !Double.isFinite(node.rho()))) {
                throw new IllegalArgumentException("Inconsistent gain node");
            }
            if (node.state() == State.ADMITTED && (node.reason() != Reason.NONE || !(node.rho() < 1)
                    || node.rho() < 0 || node.moment() < 0)) {
                throw new IllegalArgumentException("Invalid gain certificate");
            }
        }
    }

    private static int layout(CraftModel model) {
        int hash = Linearization.LAYOUT.states();
        for (var part : model.parts()) {
            hash = 31 * hash + part.getClass().getName().hashCode();
            hash = 31 * hash + part.initial().length;
        }
        for (var point : model.points()) {
            hash = 31 * hash + point.delayTicks();
        }
        return 31 * hash;
    }

    String statistics() {
        int admitted = 0;
        int solved = 0;
        Map<Reason, Integer> reasons = new TreeMap<>();
        double[] low = new double[5];
        double[] high = new double[5];
        Arrays.fill(low, Double.POSITIVE_INFINITY);
        for (var node : nodes()) {
            admitted += node.state() == State.ADMITTED ? 1 : 0;
            solved += node.state() != State.UNSOLVED ? 1 : 0;
            reasons.merge(node.reason(), 1, Integer::sum);
            if (node.state() != State.ADMITTED) {
                continue;
            }
            low[0] = Math.min(low[0], node.rho());
            high[0] = Math.max(high[0], node.rho());
            for (double delta : node.delta()) {
                low[1] = Math.min(low[1], delta);
                high[1] = Math.max(high[1], delta);
            }
            for (int output = 0; output < node.sigma().length; output++) {
                int group = 2 + output / 3;
                low[group] = Math.min(low[group], node.sigma()[output]);
                high[group] = Math.max(high[group], node.sigma()[output]);
            }
        }
        String summary = "nodes=" + size() + ",solved=" + solved + ",admitted=" + admitted + ",reasons=" + reasons;
        if (admitted == 0) {
            return summary + ",rho=unavailable,delta=unavailable,sigma=unavailable";
        }
        return summary + ",rhoUpper=[" + low[0] + "," + high[0] + "],delta=[" + low[1] + "," + high[1]
            + "],sigmaPosition=[" + low[2] + "," + high[2] + "],sigmaVelocity=[" + low[3] + "," + high[3]
            + "],sigmaAttitude=[" + low[4] + "," + high[4] + "]";
    }

    // Like TrimGrid: state bytes, float32 records, byte-plane shuffle, deflate, then base64.
    private static String encode(Node[] nodes, int controls, int states) {
        var raw = new ByteArrayOutputStream();
        int solved = 0;
        try (var output = new DataOutputStream(raw)) {
            for (var node : nodes) {
                output.writeByte(node.state().ordinal());
                output.writeByte(node.reason().ordinal());
            }
            for (var node : nodes) {
                if (node.state() == State.UNSOLVED) {
                    continue;
                }
                solved++;
                matrix(output, node.k());
                matrix(output, node.l());
                matrix(output, node.f());
                boundVector(output, node.delta());
                boundVector(output, node.sigma());
                output.writeDouble(node.moment());
                output.writeFloat(upperFloat(node.rho()));
                boundVector(output, node.mu());
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Cannot encode gain schedule", exception);
        }
        var compressed = new ByteArrayOutputStream();
        try (var output = new DeflaterOutputStream(compressed)) {
            output.write(TrimGrid.shuffle(raw.toByteArray(), 2 * nodes.length, solved,
                record(controls, states), true));
        } catch (IOException exception) {
            throw new IllegalArgumentException("Cannot compress gain schedule", exception);
        }
        return Base64.getEncoder().encodeToString(compressed.toByteArray());
    }

    private static int record(int controls, int states) {
        return Float.BYTES * (controls * states + (states + Linearization.LAYOUT.disturbances()) * states
            + controls * Linearization.LAYOUT.disturbances() + controls + 9 + 1 + TrimGrid.AXES) + Double.BYTES;
    }

    private static Node[] decode(String data, int size, int states, int controls) {
        Node[] result = new Node[size];
        try (var inflater = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))) {
            byte[] header = inflater.readNBytes(2 * size);
            if (header.length != 2 * size) {
                throw new IllegalArgumentException("Truncated gain schedule header");
            }
            int solved = 0;
            for (int index = 0; index < size; index++) {
                State.values()[header[2 * index]].ordinal();
                Reason.values()[header[2 * index + 1]].ordinal();
                solved += header[2 * index] != State.UNSOLVED.ordinal() ? 1 : 0;
            }
            int length = Math.multiplyExact(solved, record(controls, states));
            byte[] bytes = new byte[Math.addExact(header.length, length)];
            System.arraycopy(header, 0, bytes, 0, header.length);
            if (inflater.readNBytes(bytes, header.length, length) != length || inflater.read() != -1) {
                throw new IllegalArgumentException("Damaged gain schedule length");
            }
            var input = new DataInputStream(new ByteArrayInputStream(TrimGrid.shuffle(bytes,
                header.length, solved, record(controls, states), false), header.length, length));
            for (int index = 0; index < size; index++) {
                var state = State.values()[header[2 * index]];
                var reason = Reason.values()[header[2 * index + 1]];
                result[index] = state == State.UNSOLVED ? unsolved(reason)
                    : new Node(state, reason, matrix(input, controls, states),
                        matrix(input, states + Linearization.LAYOUT.disturbances(), states),
                        matrix(input, controls, Linearization.LAYOUT.disturbances()), vector(input, controls),
                        vector(input, 9), input.readDouble(), input.readFloat(), vector(input, TrimGrid.AXES));
            }
        } catch (IOException | IndexOutOfBoundsException | ArithmeticException exception) {
            throw new IllegalArgumentException("Damaged gain schedule", exception);
        }
        return result;
    }

    private static void matrix(DataOutputStream output, double[][] values) throws IOException {
        for (double[] row : values) {
            vector(output, row);
        }
    }

    private static double[][] matrix(DataInputStream input, int rows, int columns) throws IOException {
        double[][] result = new double[rows][];
        for (int row = 0; row < rows; row++) {
            result[row] = vector(input, columns);
        }
        return result;
    }

    private static float upperFloat(double value) {
        float stored = (float) value;
        return stored < value ? Math.nextUp(stored) : stored;
    }

    private static void boundVector(DataOutputStream output, double[] values) throws IOException {
        for (double value : values) {
            output.writeFloat(upperFloat(value));
        }
    }

    private static double[][] stored(double[][] values) {
        double[][] result = Linear.copy(values);
        for (double[] row : result) {
            for (int column = 0; column < row.length; column++) {
                row[column] = (float) row[column];
            }
        }
        return result;
    }

    private static void vector(DataOutputStream output, double[] values) throws IOException {
        for (double value : values) {
            output.writeFloat((float) value);
        }
    }

    private static double[] vector(DataInputStream input, int length) throws IOException {
        double[] result = new double[length];
        for (int index = 0; index < length; index++) {
            result[index] = input.readFloat();
            if (!Double.isFinite(result[index])) {
                throw new IllegalArgumentException("Non-finite gain entry");
            }
        }
        return result;
    }

    /** One retained node job or neighbour comparison per step under calibration's shared budget. */
    static final class Synthesis {
        private final CraftModel model;
        private final Vec3 origin;
        private final CraftModel.Environment environment;
        private final Envelope.Settings settings;
        private final TrimGrid grid;
        private final double[][] axes;
        private final double[][] coordinates;
        private final int[] chains;
        private final double ceiling;
        private final TreeSet<Double> speeds = new TreeSet<>();
        private final Node[] nodes;
        private final Riccati.Solution[] policies;
        private final ClosedLoop.Certificate[] certificates;
        private final double[][] allowances;
        private final Map<Integer, TrimSolve.Solution> retrims = new TreeMap<>();
        private int cursor;
        private final int[] order;
        private int edge;
        private Job job;
        private GainSchedule result;
        private int states;
        private ClosedLoop.Bounds edgeBounds;
        private int edgeSide;
        private List<ClosedLoop.Variant> edgeVariants;
        private double[] edgeNoise;
        private double[][] edgeGain;
        private int edgeVariant;
        private JointLoop.Synthesis edgeJoint;
        private final Map<Integer, Evidence> evidence = new TreeMap<>();

        private record Evidence(double[][] metric, double[][] noise, double[] bounds, double[][] f,
                                Linearization.Result nominal, double[][] observer,
                                List<ClosedLoop.Variant> variants) {
        }

        Synthesis(CraftModel model, Vec3 origin, CraftModel.Environment environment,
                  Envelope.Settings settings, TrimGrid grid, double ceiling) {
            this.model = model;
            this.origin = origin;
            this.environment = environment;
            this.settings = settings;
            this.grid = grid;
            this.ceiling = ceiling;
            axes = grid.axes();
            Arrays.stream(axes[0]).forEach(speeds::add);
            chains = model.points().stream().mapToInt(point -> Math.max(0, point.delayTicks())).toArray();
            nodes = new Node[grid.size()];
            coordinates = new double[nodes.length][];
            Integer[] traversal = new Integer[nodes.length];
            for (int node = 0; node < nodes.length; node++) {
                traversal[node] = node;
                coordinates[node] = grid.coordinates(node);
            }
            Arrays.sort(traversal, Comparator.comparingDouble(node -> {
                double sum = 0;
                double[] demand = coordinates[node];
                for (int axis = 0; axis < demand.length; axis++) {
                    double extent = Math.max(Math.abs(axes[axis][0]), Math.abs(axes[axis][axes[axis].length - 1]));
                    sum += extent > 0 ? Math.abs(demand[axis]) / extent : 0;
                }
                return sum;
            }));
            order = Arrays.stream(traversal).mapToInt(Integer::intValue).toArray();
            Arrays.fill(nodes, unsolved(Reason.TRIM));
            policies = new Riccati.Solution[nodes.length];
            certificates = new ClosedLoop.Certificate[nodes.length];
            allowances = new double[nodes.length][];
        }

        boolean step() {
            if (result != null) {
                return true;
            }
            if (cursor < nodes.length) {
                if (job == null) {
                    int node = order[cursor];
                    if (grid.state(node) == 0 || grid.state(node) == TrimGrid.FAILED
                            || grid.state(node) == TrimGrid.NO_SEED) {
                        nodes[node] = unsolved(grid.state(node) == TrimGrid.FAILED
                            ? Reason.TRIM_FAILED : Reason.TRIM_NO_SEED);
                        cursor++;
                        return false;
                    }
                    job = new Job(node);
                }
                try {
                    if (job.step()) {
                        LOGGER.debug("LQR_PROGRESS node={} of={} state={} reason={}", job.node, grid.size(),
                            nodes[job.node].state(), nodes[job.node].reason());
                        job = null;
                        cursor++;
                    }
                } catch (IllegalArgumentException exception) {
                    job.diagnostic(exception.toString());
                    job.reject(Reason.BRYSON);
                    LOGGER.debug("LQR_PROGRESS node={} of={} state={} reason={} error={}", job.node, grid.size(),
                        nodes[job.node].state(), nodes[job.node].reason(), exception.toString());
                    job = null;
                    cursor++;
                }
                return false;
            }
            int directions = 1;
            for (int axis = 0; axis < TrimGrid.AXES; axis++) {
                directions *= 3; // Preceding, same or following coordinate along each axis.
            }
            if (edge < nodes.length * directions) {
                int node = edge / directions;
                int[] adjacent = adjacent(node, edge % directions);
                if (adjacent[0] > node) {
                    if (!neighbours(node, adjacent[0], adjacent[1])) {
                        return false;
                    }
                }
                edge++;
                return false;
            }
            result = new GainSchedule(axes, model.points().size(), states, layout(model), nodes);
            return true;
        }

        GainSchedule result() {
            if (result == null) {
                throw new IllegalStateException("Incomplete gain synthesis");
            }
            return result;
        }

        TrimGrid grid() {
            return grid.retrimmed(retrims);
        }

        double[] refinedSpeeds() {
            return speeds.size() == axes[0].length ? null : speeds.stream().mapToDouble(Double::doubleValue).toArray();
        }

        private void refine(int first, int second, int axis) {
            if (axis != 0) {
                return;
            }
            double low = grid.coordinates(first)[axis];
            double high = grid.coordinates(second)[axis];
            // Stop bisection at the trim solver's existing relative demand resolution.
            if (high - low > axes[0][axes[0].length - 1] * Trim.ACCURACY) {
                speeds.add((low + high) / 2);
            }
        }

        /** All vertices sharing a cell, including diagonal vertices; axis is set only for a direct edge. */
        private int[] adjacent(int node, int direction) {
            int other = 0;
            int stride = grid.size();
            int changed = 0;
            int along = -1;
            for (int axis = 0; axis < axes.length; axis++) {
                stride /= axes[axis].length;
                int offset = direction % 3 - 1;
                direction /= 3;
                int index = node / stride % axes[axis].length + offset;
                if (index < 0 || index >= axes[axis].length) {
                    return new int[] {-1, -1};
                }
                other = other * axes[axis].length + index;
                if (offset != 0) {
                    changed++;
                    along = axis;
                }
            }
            return new int[] {other, changed == 1 ? along : -1};
        }

        private boolean diagnosticNode(int node) {
            double[] demand = coordinates[node];
            return demand[0] <= (axes[0].length > 1 ? axes[0][1] : 0)
                && Arrays.stream(demand, 1, demand.length).allMatch(value -> value == 0);
        }

        private boolean neighbours(int first, int second, int axis) {
            if (second < 0 || certificates[first] == null || certificates[second] == null) {
                return true;
            }
            int node = edgeSide == 0 ? first : second;
            int other = edgeSide == 0 ? second : first;
            var source = evidence.get(node);
            var old = nodes[node];
            try {
                if (edgeBounds == null) {
                    if (edgeVariants == null) {
                        edgeVariants = new ArrayList<>();
                        edgeNoise = source.bounds().clone();
                        edgeGain = JointLoop.gain(policies[other].k(), source.f());
                        edgeVariant = 0;
                    }
                    if (edgeVariant < source.variants().size()) {
                        var value = source.variants().get(edgeVariant);
                        if (edgeJoint == null) {
                            var swapped = new ClosedLoop.Variant(value.a(), value.b(),
                                policies[other].k(), value.e());
                            edgeJoint = new JointLoop.Synthesis(source.nominal().plant(), swapped, source.observer(),
                                source.f());
                        }
                        if (!edgeJoint.step()) {
                            return false;
                        }
                        edgeVariants.add(edgeJoint.result(policies[other].k()));
                        edgeJoint = null;
                        edgeVariant++;
                        return false;
                    }
                    double[] fixedLimits = Arrays.copyOf(allowances[node], 9 + model.points().size());
                    double[] directMeasurement = new double[model.points().size()];
                    double[] fixedFractions = retrims.containsKey(node) ? retrims.get(node).fractions()
                        : grid.sample(grid.coordinates(node)).fractions();
                    for (int input = 0; input < fixedFractions.length; input++) {
                        double measured = 0;
                        for (int state = 0; state < states; state++) {
                            measured += Math.abs(policies[other].k()[input][state]) * source.bounds()[states + state];
                        }
                        // An edge check cannot retrim. Its partial sum may reject against the actual fixed room,
                        // including measurement feed-through, without waiting for the rest of the infinite sum.
                        directMeasurement[input] = measured;
                        fixedLimits[9 + input] = Math.min(fixedFractions[input], 1 - fixedFractions[input]) - measured;
                    }
                    edgeBounds = new ClosedLoop.Bounds(source.metric(),
                        JointLoop.controlGain(policies[other].k(), source.f()),
                        edgeVariants, source.noise(), edgeNoise, outputs(source.metric().length))
                        .limits(fixedLimits)
                        .constant(3 * states, Linearization.LAYOUT.disturbances(),
                            JointLoop.initial(states, source.metric().length, Linearization.LAYOUT.disturbances()),
                            JointLoop.direct(9, source.f()));
                    if (diagnosticNode(node) && LOGGER.isDebugEnabled()) {
                        LOGGER.debug("LQR_EDGE demand={} other={} directMeasurement={}",
                            Arrays.toString(coordinates[node]), other, Arrays.toString(directMeasurement));
                        edgeBounds.trace(detail -> LOGGER.debug("LQR_EDGE demand={} other={} {}",
                            Arrays.toString(coordinates[node]), other, detail));
                    }
                }
                if (!edgeBounds.step()) {
                    return false;
                }
                var checked = edgeBounds.result();
                double[] sigma = old.sigma().clone();
                double[] delta = old.delta().clone();
                boolean admitted = old.state() == State.ADMITTED;
                for (int output = 0; output < sigma.length; output++) {
                    sigma[output] = Math.max(sigma[output], checked.sigma()[output]);
                    admitted &= sigma[output] <= allowances[node][output];
                }
                for (int input = 0; input < delta.length; input++) {
                    double measured = 0;
                    for (int state = 0; state < states; state++) {
                        measured += Math.abs(policies[other].k()[input][state]) * source.bounds()[states + state];
                    }
                    delta[input] = Math.max(delta[input], checked.delta()[input] + measured);
                }
                admitted &= TrimGrid.within(retrims.containsKey(node) ? retrims.get(node).fractions()
                    : grid.sample(grid.coordinates(node)).fractions(), delta, delta);
                double[] mu = old.mu().clone();
                if (axis >= 0) {
                    double distance = Math.abs(grid.coordinates(other)[axis] - grid.coordinates(node)[axis]);
                    double change = 0;
                    var next = evidence.get(other);
                    for (int index = 0; index < source.variants().size(); index++) {
                        var a = source.variants().get(index);
                        var b = next.variants().get(index);
                        double stateChange = Linear.norm(Linear.add(a.a(), b.a(), -1));
                        double inputChange = Linear.norm(Linear.add(a.b(), b.b(), -1));
                        double gainChange = Linear.norm(Linear.add(a.k(), b.k(), -1));
                        double input = Math.max(Linear.norm(a.b()), Linear.norm(b.b()));
                        double gain = Math.max(Linear.norm(a.k()), Linear.norm(b.k()));
                        change = Math.max(change, stateChange + inputChange * gain + input * gainChange);
                    }
                    // Quintic smoothstep has maximum derivative 15/8 on [0,1].
                    mu[axis] = Math.max(mu[axis], (15.0 / 8) * change / distance);
                }
                nodes[node] = new Node(admitted ? State.ADMITTED : State.SOLVED,
                    admitted ? Reason.NONE : Reason.NEIGHBOUR, old.k(), old.l(), old.f(), delta, sigma,
                    Math.max(old.moment(), checked.moment()),
                    Math.max(old.rho(), checked.rho()), mu);
            } catch (IllegalArgumentException exception) {
                nodes[node] = new Node(State.SOLVED, Reason.NEIGHBOUR, old.k(), old.l(), old.f(), old.delta(),
                    old.sigma(), old.moment(), old.rho(), old.mu());
            }
            edgeBounds = null;
            edgeVariants = null;
            edgeJoint = null;
            edgeNoise = null;
            edgeGain = null;
            if (++edgeSide == 2) {
                edgeSide = 0;
                return true;
            }
            return false;
        }

        private final class Job {
            private final int node;
            private final double[] demand;
            private final TrimGrid.Sample trim;
            private double[] fractions;
            private double pitch;
            private double roll;
            private double[] delta;
            private double[] half;
            private double[] allowed;
            private double[] process;
            private double[] measurement;
            private ClosedLoop.Bounds peakBounds;
            private JointLoop.Synthesis joint;
            private List<ClosedLoop.Variant> jointPlants;
            private int jointIndex;
            private Evidence localEvidence;
            private List<ClosedLoop.Variant> shapedVariants;
            private Trim.Build hullBuild;
            private double[] bias;
            private double[] wrench;
            private Linearization.Mapping mapping;
            private Linearization.Synthesis linearization;
            private Linearization.Result plant;
            private Riccati.Synthesis riccati;
            private Riccati.Solution policy;
            private OffsetFree.Synthesis offsetFree;
            private OffsetFree.Solution regulator;
            private DisturbanceObserver.WrenchSynthesis observer;
            private boolean observerReady;
            private double[][] observedGain;
            private boolean policyStored;
            private int iteration;
            private boolean coldRetry;
            private boolean authorityRetried;
            private double[] nextHalf;
            private TrimSolve retrim;
            private TrimSolve.Solution finalTrim;
            private ClosedLoop.Certificate certificate;
            private CraftModel.State body;
            private double heading;
            private double turn;
            private final List<ClosedLoop.Variant> variants = new ArrayList<>();
            private Linearization.Synthesis variant;
            private Linearization.Mapping variantMapping;
            private final List<Linearization.Result> derivatives = new ArrayList<>();
            private boolean observerBoundsFinal;
            private int variantIndex = -1;

            Job(int node) {
                this.node = node;
                demand = coordinates[node];
                trim = grid.sample(demand);
                fractions = trim.fractions();
                pitch = trim.pitch();
                roll = trim.roll();
                delta = new double[fractions.length];
                Arrays.fill(delta, ClosedLoop.HALF_LEVEL);
            }

            boolean step() {
                if (retrim != null) {
                    if (!retrim.step()) {
                        return false;
                    }
                    var solution = retrim.solution();
                    if (solution == null || !TrimGrid.within(solution.fractions(), delta, delta)) {
                        diagnostic("retrim " + retrim.diagnostics() + " fractions=" + (solution == null ? "unavailable"
                            : Arrays.toString(solution.fractions())) + " requiredReserve=" + Arrays.toString(delta)
                            + " nominalFractions=" + Arrays.toString(fractions));
                        return reject(authorityRetried && certificate == null ? Reason.AUTHORITY : Reason.RESERVE);
                    }
                    finalTrim = solution;
                    fractions = solution.fractions();
                    pitch = solution.pitch();
                    roll = solution.roll();
                    retrim = null;
                    linearization = null;
                    riccati = null;
                    observer = null;
                }
                if (linearization == null) {
                    if (!TrimGrid.within(fractions, delta, delta)) {
                        if (authorityRetried) {
                            return reject(Reason.AUTHORITY);
                        }
                        authorityRetried = true;
                        retrim = new TrimSolve(model, environment, settings, origin,
                            TrimSolve.Demand.of(demand), new TrimSolve.Guess(pitch, roll, fractions))
                            .fractionBounds(delta, delta).derivatives();
                        return false;
                    }
                    var orientation = Trim.orientation(model.forward(), pitch, roll);
                    turn = demand[0] > 0 ? demand[2] / demand[0] : 0;
                    Vec3 omega = CraftModel.vector(orientation.transformInverse(new org.joml.Vector3d(0, turn, 0)));
                    body = new CraftModel.State(origin, orientation,
                        model.forward().scale(demand[0]).add(0, demand[1], 0), omega);
                    heading = Trajectory.heading(model.forward());
                    // Synthesize for the upper endpoint of timing uncertainty; the same history is available online.
                    mapping = new Linearization.Mapping(model, environment, body, fractions, heading, turn,
                        chains, 1);
                    states = mapping.size();
                    allowed = widths(model, body, fractions, environment, settings, mapping.size(), chains,
                        pitch, roll);
                    diagnostic("allowed=" + Arrays.toString(Arrays.copyOf(allowed, 12)));
                    half = nextHalf == null ? new double[allowed.length] : nextHalf.clone();
                    for (int index = 0; index < half.length; index++) {
                        half[index] = Math.max(roundoff(allowed[index]), half[index]);
                    }
                    wrench = new double[Linearization.LAYOUT.disturbances()];
                    // A floating-point wrench floor is the smallest modeled unknown load, not a gameplay margin.
                    double weight = model.mass() * environment.gravity().apply(origin).length();
                    for (int axis = 0; axis < wrench.length; axis++) {
                        wrench[axis] = roundoff(axis < 3 ? weight : weight * model.size().length() / 2);
                    }
                    // Pressure is a known scheduling parameter. The route's exact trim at its actual position
                    // supplies its steady load; endpoint derivatives below still certify the pressure uncertainty
                    // in the feedback dynamics. Charging the whole origin-to-ceiling load here a second time
                    // would ask feedback to replace that feed-forward, even at a stationary reference.
                    linearization = new Linearization.Synthesis(mapping, half, delta, wrench)
                        .roundedInputs(delta);
                    return false;
                }
                if (plant == null) {
                    if (!linearization.step()) {
                        return false;
                    }
                    plant = linearization.result();
                    derivatives.add(plant);
                    for (int row = 0; row < states; row++) {
                        double authority = 0;
                        for (int input = 0; input < fractions.length; input++) {
                            authority += Math.abs(plant.b()[row][input]) * delta[input];
                        }
                        if (plant.cross()[row] > authority + roundoff(allowed[row])) {
                            return reject(Reason.SUPERPOSITION);
                        }
                    }
                    double[][] q = new double[states][states];
                    double[][] r = new double[fractions.length][fractions.length];
                    for (int state = 0; state < states; state++) {
                        q[state][state] = 1 / (allowed[state] * allowed[state]);
                    }
                    for (int input = 0; input < fractions.length; input++) {
                        double authority = Math.min(fractions[input], 1 - fractions[input]);
                        r[input][input] = 1 / (authority * authority);
                    }
                    double[][] seed = policy == null ? null : policy.k();
                    if (seed == null) {
                        double nearest = Double.POSITIVE_INFINITY;
                        for (int previous = 0; previous < policies.length; previous++) {
                            if (policies[previous] == null) {
                                continue;
                            }
                            double distance = 0;
                            for (int axis = 0; axis < demand.length; axis++) {
                                double span = axes[axis][axes[axis].length - 1] - axes[axis][0];
                                double difference = span > 0
                                    ? (coordinates[previous][axis] - demand[axis]) / span : 0;
                                distance += difference * difference;
                            }
                            if (distance < nearest) {
                                nearest = distance;
                                seed = policies[previous].k();
                            }
                        }
                    }
                    coldRetry = seed != null;
                    policyStored = false;
                    riccati = new Riccati.Synthesis(plant.a(), plant.b(), q, r, seed);
                    return false;
                }
                if (policy == null || observer == null) {
                    if (!riccati.step()) {
                        return false;
                    }
                    var solved = riccati.result();
                    if (solved == null) {
                        if (coldRetry) {
                            coldRetry = false;
                            double[][] q = new double[states][states];
                            double[][] r = new double[fractions.length][fractions.length];
                            for (int state = 0; state < states; state++) {
                                q[state][state] = 1 / (allowed[state] * allowed[state]);
                            }
                            for (int input = 0; input < fractions.length; input++) {
                                double authority = Math.min(fractions[input], 1 - fractions[input]);
                                r[input][input] = 1 / (authority * authority);
                            }
                            riccati = new Riccati.Synthesis(plant.a(), plant.b(), q, r);
                            return false;
                        }
                        return reject(Reason.RICCATI);
                    }
                    if (!policyStored) {
                        policy = new Riccati.Solution(solved.p(), stored(solved.k()));
                        policyStored = true;
                        if (diagnosticNode() && LOGGER.isDebugEnabled()) {
                            diagnostic("closed=" + Arrays.deepToString(Linear.add(plant.a(),
                                Linear.multiply(plant.b(), policy.k()), -1)));
                        }
                    }
                    if (regulator == null) {
                        try {
                            if (offsetFree == null) {
                                offsetFree = new OffsetFree.Synthesis(plant.plant(), Linearization.LAYOUT, policy.k(), allowed, fractions);
                            }
                            if (!offsetFree.step()) {
                                return false;
                            }
                            var balanced = offsetFree.result();
                            regulator = new OffsetFree.Solution(balanced.state(), balanced.input(),
                                stored(balanced.feedForward()));
                        } catch (IllegalArgumentException exception) {
                            return reject(Reason.OFFSET_FREE);
                        }
                    }
                    if (hullBuild == null) {
                        hullBuild = new Trim.Build(model, body, environment);
                        return false;
                    }
                    if (bias == null) {
                        if (!hullBuild.step()) {
                            return false;
                        }
                        var hull = hullBuild.result();
                        var actual = model.wrench(body, model.targetsContinuous(fractions, body), environment);
                        bias = hull.error(body.world(actual.force()), actual.torque(), fractions);
                        for (int axis = 0; axis < wrench.length; axis++) {
                            wrench[axis] += Math.abs(bias[axis]) * hull.weight() * (axis < 3 ? 1 : hull.length());
                        }
                    }
                    measurement = new double[states];
                    process = plant.residual().clone();
                    for (int row = 0; row < states; row++) {
                        measurement[row] = roundoff(allowed[row]);
                        process[row] += measurement[row];
                    }
                    observer = new DisturbanceObserver.WrenchSynthesis(Linearization.LAYOUT, plant.a(), plant.e(), process,
                        observerWrench(), measurement, allowed[0] / allowed[3] / Linearization.TICK);
                    return false;
                }
                if (!observerReady) {
                    if (!observer.step()) {
                        return false;
                    }
                    if (observer.gain() == null) {
                        return reject(Reason.OBSERVER);
                    }
                    observedGain = stored(observer.gain());
                    observerReady = true;
                    variants.add(new ClosedLoop.Variant(plant.a(), plant.minus(), policy.k(), plant.e()));
                    variants.add(new ClosedLoop.Variant(plant.a(), plant.plus(), policy.k(), plant.e()));
                    return false;
                }
                // The endpoints of the pressure range, each with the measured delay and its one-tick uncertainty.
                if (variantIndex < 2 * (2 * fractions.length + 1) - 1) {
                    if (variant == null) {
                        int perEndpoint = 2 * fractions.length + 1;
                        int index = (variantIndex + 1) % perEndpoint;
                        int shift = index == 0 ? 0 : index % 2 == 1 ? -1 : 1;
                        int point = index == 0 ? -1 : (index - 1) / 2;
                        var env = variantIndex + 1 < perEndpoint ? environment : new CraftModel.Environment(
                            environment.gravity(), position -> environment.pressure().applyAsDouble(
                                position.add(0, ceiling > 0 ? ceiling - origin.y : 0, 0)),
                            environment.substeps(), environment.approximateDrag(), environment.ground(),
                            environment.wheelSupport());
                        variantMapping = new Linearization.Mapping(model, env, body, fractions,
                            heading, turn, chains, shift, point);
                        variant = new Linearization.Synthesis(variantMapping, half, delta, wrench)
                            .roundedInputs(delta);
                    }
                    if (!variant.step()) {
                        return false;
                    }
                    var derivative = variant.result();
                    derivatives.add(derivative);
                    variants.add(new ClosedLoop.Variant(derivative.a(), derivative.minus(), policy.k(),
                        derivative.e()));
                    variants.add(new ClosedLoop.Variant(derivative.a(), derivative.plus(), policy.k(),
                        derivative.e()));
                    for (int row = 0; row < process.length; row++) {
                        process[row] = Math.max(process[row], derivative.residual()[row] + measurement[row]);
                    }
                    variant = null;
                    variantIndex++;
                    return false;
                }
                if (!observerBoundsFinal) {
                    observerBoundsFinal = true;
                    observer = new DisturbanceObserver.WrenchSynthesis(Linearization.LAYOUT, plant.a(), plant.e(), process,
                        observerWrench(), measurement, allowed[0] / allowed[3] / Linearization.TICK);
                    observerReady = false;
                    return false;
                }
                int shapedStates = states + Linearization.LAYOUT.disturbances() + fractions.length;
                if (jointPlants == null) {
                    jointPlants = new ArrayList<>(variants);
                    for (var derivative : derivatives) {
                        jointPlants.add(new ClosedLoop.Variant(derivative.a(), derivative.b(), policy.k(),
                            derivative.e()));
                    }
                    shapedVariants = new ArrayList<>();
                }
                if (jointIndex < jointPlants.size()) {
                    if (joint == null) {
                        joint = new JointLoop.Synthesis(plant.plant(), jointPlants.get(jointIndex), observedGain,
                            regulator.feedForward());
                    }
                    if (!joint.step()) {
                        return false;
                    }
                    shapedVariants.add(joint.result(policy.k()));
                    joint = null;
                    jointIndex++;
                    return false;
                }
                if (peakBounds == null) {
                    double[][] metric = Linear.identity(shapedStates);
                    for (int state = 0; state < states; state++) {
                        metric[state][state] = 1 / (allowed[state] * allowed[state]);
                    }
                    double[] disturbanceScale = wrenchProjection(allowed, wrench.clone());
                    for (int axis = 0; axis < wrench.length; axis++) {
                        metric[states + axis][states + axis] = 1
                            / (disturbanceScale[axis] * disturbanceScale[axis]);
                    }
                    for (int input = 0; input < fractions.length; input++) {
                        int carry = states + Linearization.LAYOUT.disturbances() + input;
                        metric[carry][carry] = 1 / Math.pow(ClosedLoop.HALF_LEVEL, 2);
                    }
                    double[] bounds = new double[3 * states + 2 * Linearization.LAYOUT.disturbances() + fractions.length];
                    System.arraycopy(process, 0, bounds, 0, states);
                    System.arraycopy(measurement, 0, bounds, states, states);
                    System.arraycopy(measurement, 0, bounds, 2 * states, states);
                    System.arraycopy(wrench, 0, bounds, 3 * states, wrench.length);
                    Arrays.fill(bounds, 3 * states + 2 * wrench.length, bounds.length, ClosedLoop.HALF_LEVEL);
                    // Each variant supplies its own injection; do not retain a redundant dense zero matrix.
                    double[][] noise = new double[0][0];
                    peakBounds = new ClosedLoop.Bounds(metric,
                        JointLoop.controlGain(policy.k(), regulator.feedForward()), shapedVariants, noise,
                        bounds, physicalOutputs(states, shapedStates)).limits(Arrays.copyOf(allowed, 9))
                        .constant(3 * states, wrench.length, JointLoop.initial(states, shapedStates, Linearization.LAYOUT.disturbances()),
                            JointLoop.direct(states, regulator.feedForward()));
                    if (diagnosticNode() && LOGGER.isDebugEnabled()) {
                        peakBounds.trace(this::diagnostic);
                        diagnostic("process=" + Arrays.toString(process)
                            + " measurement=" + Arrays.toString(measurement)
                            + " wrench=" + Arrays.toString(wrench) + " bias=" + Arrays.toString(bias)
                            + " weight=" + (model.mass() * environment.gravity().apply(origin).length())
                            + " length=" + (model.size().length() / 2));
                    }
                    localEvidence = new Evidence(metric, noise, bounds, regulator.feedForward(), plant, observedGain,
                        List.copyOf(jointPlants));
                }
                try {
                    if (!peakBounds.step()) {
                        return false;
                    }
                    certificate = peakBounds.result();
                    if (diagnosticNode() && LOGGER.isDebugEnabled()) {
                        for (int input = 0; input < fractions.length; input++) {
                            diagnostic("control=" + input + " fraction=" + fractions[input] + " slope="
                                + Arrays.toString(hullBuild.result().curve(input).slope(fractions[input])));
                        }
                    }
                    diagnostic("candidate rhoUpper=" + certificate.rho() + " sigma="
                        + Arrays.toString(certificate.sigma()) + " delta=" + Arrays.toString(certificate.delta()));
                } catch (ClosedLoop.ReserveLimit exception) {
                    diagnostic(exception.getMessage());
                    return reject(Reason.RESERVE);
                } catch (ClosedLoop.OutputLimit exception) {
                    diagnostic(exception.getMessage());
                    return reject(Reason.OUTPUT);
                } catch (IllegalArgumentException exception) {
                    diagnostic(exception.getMessage());
                    return reject(Reason.CONTRACTION);
                }
                if (!(upperFloat(certificate.rho()) < 1)) {
                    return reject(Reason.CONTRACTION);
                }
                for (int output = 0; output < 9; output++) {
                    if (certificate.sigma()[output] > allowed[output]) {
                        return reject(Reason.OUTPUT);
                    }
                }
                double change = 0;
                boolean expand = false;
                nextHalf = half.clone();
                for (int state = 0; state < states; state++) {
                    double reached = certificate.sigma()[state];
                    if (reached > half[state] + roundoff(allowed[state])) {
                        expand = true;
                        // The initial box contains only roundoff: first establish a measured envelope. Then
                        // repeat a positive correction to bracket an attracting fixed point from outside.
                        // The next full certificate must prove self-containment; no contraction is assumed.
                        nextHalf[state] = Math.nextUp(iteration == 0 ? reached : reached + (reached - half[state]));
                    }
                }
                double[] next = certificate.delta().clone();
                for (int input = 0; input < next.length; input++) {
                    for (int state = 0; state < states; state++) {
                        next[input] += Math.abs(policy.k()[input][state]) * measurement[state];
                    }
                }
                for (int input = 0; input < delta.length; input++) {
                    change = Math.max(change, Math.abs(next[input] - delta[input]));
                }
                // Even a sub-half-level reserve change can add an applied level at a rounding boundary.
                boolean expandControl = !linearization.coversRoundedInputs(next);
                delta = next;
                diagnostic("nextReserve=" + Arrays.toString(delta));
                boolean needsRetrim = !TrimGrid.within(fractions, delta, delta);
                // A symmetric reserve at half the [0,1] range leaves no open fraction interval.
                if (Arrays.stream(delta).anyMatch(value -> value >= 0.5)) {
                    return reject(Reason.RESERVE);
                }
                if (expand || expandControl || needsRetrim || change >= ClosedLoop.HALF_LEVEL) {
                    // Numerical fixed-point guard; convergence is one half-level of command quantization.
                    if (++iteration >= 16) {
                        return reject(Reason.RESERVE_UNCONVERGED);
                    }
                    if (needsRetrim || change >= ClosedLoop.HALF_LEVEL) {
                        retrim = new TrimSolve(model, environment, settings, origin,
                            TrimSolve.Demand.of(demand), new TrimSolve.Guess(pitch, roll,
                                fractions)).fractionBounds(delta, delta).derivatives();
                    } else {
                        linearization = null;
                        riccati = null;
                        observer = null;
                    }
                    plant = null;
                    observerReady = false;
                    peakBounds = null;
                    joint = null;
                    jointPlants = null;
                    jointIndex = 0;
                    localEvidence = null;
                    shapedVariants = null;
                    offsetFree = null;
                    regulator = null;
                    hullBuild = null;
                    bias = null;
                    observerBoundsFinal = false;
                    derivatives.clear();
                    variants.clear();
                    variantIndex = -1;
                    return false;
                }
                if (finalTrim != null) {
                    retrims.put(node, finalTrim);
                }
                policies[node] = policy;
                certificates[node] = certificate;
                evidence.put(node, localEvidence);
                allowances[node] = allowed;
                nodes[node] = new Node(State.ADMITTED, Reason.NONE, policy.k(), observedGain,
                    regulator.feedForward(), delta,
                    Arrays.copyOf(certificate.sigma(), 9), certificate.moment(), certificate.rho(),
                    new double[TrimGrid.AXES]);
                return true;
            }

            private double[] observerWrench() {
                double[] covariance = new double[wrench.length];
                for (int axis = 0; axis < covariance.length; axis++) {
                    // A constant load's amplitude is initial uncertainty, not a per-tick random-walk increment.
                    covariance[axis] = roundoff(wrench[axis]);
                }
                return wrenchProjection(process, covariance);
            }

            private double[] wrenchProjection(double[] stateBounds, double[] result) {
                double responseTicks = allowed[0] / allowed[3] / Linearization.TICK;
                for (int axis = 0; axis < result.length; axis++) {
                    int first = axis < 3 ? 3 : 9;
                    double projection = 0;
                    double norm = 0;
                    for (int row = first; row < first + 3; row++) {
                        projection += Math.abs(plant.e()[row][axis]) * stateBounds[row];
                        norm += plant.e()[row][axis] * plant.e()[row][axis];
                    }
                    if (norm > 0) {
                        // Wrench needed to correct the supplied velocity scale over the model's response time.
                        result[axis] = Math.max(result[axis], projection / norm / responseTicks);
                    }
                }
                return result;
            }

            private boolean diagnosticNode() {
                return Synthesis.this.diagnosticNode(node);
            }

            private void diagnostic(String detail) {
                if (diagnosticNode()) {
                    LOGGER.debug("LQR_NODE demand={} iteration={} {}", Arrays.toString(demand), iteration, detail);
                }
            }

            private boolean reject(Reason reason) {
                diagnostic("rejected=" + reason);
                if (policy == null) {
                    nodes[node] = unsolved(reason);
                } else {
                    policies[node] = policy;
                    double[][] gain = !observerReady
                        ? new double[states + Linearization.LAYOUT.disturbances()][states] : observedGain;
                    nodes[node] = new Node(State.SOLVED, reason, policy.k(), gain,
                        regulator == null ? new double[fractions.length][Linearization.LAYOUT.disturbances()]
                            : regulator.feedForward(), delta,
                        certificate == null ? new double[9] : Arrays.copyOf(certificate.sigma(), 9),
                        certificate == null ? 0 : certificate.moment(), certificate == null ? 0 : certificate.rho(),
                        new double[TrimGrid.AXES]);
                }
                return true;
            }
        }
    }

    private static double[][] physicalOutputs(int count, int states) {
        double[][] result = new double[count][states];
        for (int index = 0; index < count; index++) {
            result[index][index] = 1;
        }
        return result;
    }

    private static double[][] outputs(int states) {
        double[][] result = new double[9][states];
        for (int index = 0; index < result.length; index++) {
            result[index][index] = 1;
        }
        return result;
    }

    /** Float32 persistence and engine coordinates determine the rounding scale. */
    private static double roundoff(double scale) {
        return Math.max(Double.MIN_NORMAL, Math.ulp((float) scale));
    }

    static double[] widths(CraftModel model, CraftModel.State body, double[] fractions,
                                    CraftModel.Environment environment, Envelope.Settings settings,
                                    int size, int[] chains, double pitch, double roll) {
        double[] result = new double[size];
        // Control points act in parallel. Only paths with local control authority set the response time.
        double delay = 0;
        var targets = model.targetsContinuous(fractions, body);
        double spool = 0;
        int offset = Linearization.LAYOUT.states();
        for (int part = 0; part < model.parts().size(); part++) {
            var component = model.parts().get(part);
            double[] target = targets.get(part);
            for (int axis = 0; axis < target.length; axis++) {
                double[] perturbed = target.clone();
                double step = roundoff(Math.max(1, Math.abs(target[axis])));
                perturbed[axis] += step;
                double response = (component.advance(perturbed, target, body)[axis] - target[axis]) / step;
                double room = 0;
                for (int input = 0; input < fractions.length; input++) {
                    double[] u = fractions.clone();
                    double authority = Math.min(u[input], 1 - u[input]);
                    u[input] += authority;
                    double high = model.targetsContinuous(u, body).get(part)[axis];
                    u[input] -= 2 * authority;
                    double low = model.targetsContinuous(u, body).get(part)[axis];
                    double reach = Math.min(Math.abs(high - target[axis]), Math.abs(target[axis] - low));
                    room += reach;
                    if (reach > 0) {
                        // The known timing uncertainty is one tick; use its upper latency endpoint.
                        delay = Math.max(delay, (model.points().get(input).delayTicks() + 1)
                            * Linearization.TICK);
                    }
                }
                if (room > 0 && response > 0 && response < 1) {
                    // advance differentiates the retained state (1-r), not the target chase r.
                    spool = Math.max(spool, -Linearization.TICK / Math.log(response));
                }
                result[offset++] = Math.max(roundoff(Math.max(1, Math.abs(target[axis]))), room);
            }
        }
        double tau = Math.max(Linearization.TICK, delay + spool); // A memoryless actuator still acts on a discrete tick.
        for (int input = 0; input < chains.length; input++) {
            for (int tap = 0; tap < chains[input]; tap++) {
                result[offset++] = Math.min(fractions[input], 1 - fractions[input]);
            }
        }
        double bank = Math.toRadians(settings.bankDegrees());
        double[] angle = {bank - Math.abs(pitch),
            Math.atan(settings.clearance() / (model.size().length() / 2)), bank - Math.abs(roll)};
        double[] acceleration = new double[3];
        var inverseInertia = model.inertia().invert();
        var nominalLoad = model.wrench(body, targets, environment);
        for (int input = 0; input < fractions.length; input++) {
            double authority = Math.min(fractions[input], 1 - fractions[input]);
            double[] command = fractions.clone();
            command[input] += authority;
            var high = model.wrench(body, model.targetsContinuous(command, body), environment);
            command[input] -= 2 * authority;
            var low = model.wrench(body, model.targetsContinuous(command, body), environment);
            var plus = inverseInertia.transform(CraftModel.joml(high.torque().subtract(nominalLoad.torque())));
            var minus = inverseInertia.transform(CraftModel.joml(nominalLoad.torque().subtract(low.torque())));
            for (int axis = 0; axis < 3; axis++) {
                acceleration[axis] += Math.min(Math.abs(plus.get(axis)), Math.abs(minus.get(axis)));
            }
        }
        for (int axis = 0; axis < 3; axis++) {
            // A symmetric accelerate/decelerate maneuver corrects at most alpha*tau^2/4 from rest.
            angle[axis] = Math.min(angle[axis], acceleration[axis] * tau * tau / 4);
        }
        for (int axis = 0; axis < 3; axis++) {
            result[axis] = settings.clearance();
            result[3 + axis] = result[axis] / tau;
            result[6 + axis] = angle[axis];
            result[9 + axis] = angle[axis] / tau;
        }
        for (double width : result) {
            if (!(width > 0) || !Double.isFinite(width)) {
                throw new IllegalArgumentException("No positive Bryson allowance");
            }
        }
        return result;
    }
}
