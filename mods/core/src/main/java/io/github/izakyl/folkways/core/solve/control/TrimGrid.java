package io.github.izakyl.folkways.core.solve.control;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * Zero-torque trims on a structured grid over the full translational demand: horizontal speed, vertical speed,
 * lateral and longitudinal acceleration (heading frame). Each solved node stores pitch, roll, every actuator
 * fraction, the hull headroom, whether the configured reserve box and bank limit admit it, and the exact
 * implicit-function derivative of pitch, roll and fractions with respect to the four demand axes.
 *
 * <p>Interpolation blends the nodes' local second-order Taylor models with tensor products of the quintic
 * smoothstep. The weights have vanishing first and second derivatives at the nodes, so the interpolant is C2
 * across cells, reproduces each node's value and stored derivative exactly, and reproduces quadratics. Node
 * second derivatives are central differences of the neighbours' exact Jacobians. Attitude can therefore be
 * differentiated twice along a trajectory (angular velocity and acceleration) without kinks at cell faces.
 */
final class TrimGrid {
    static final int AXES = 4;
    private static final byte UNSOLVED = 0;
    private static final byte SOLVED = 1;
    private static final byte ADMITTED = 2;
    static final byte FAILED = 3;
    static final byte NO_SEED = 4;
    private static final double[] VERTICAL_SPEEDS = {1, 3, 7};
    private static final double[] ACCELERATIONS = {0.5, 1};

    private final double[][] axes;
    private final double[] forward;
    private final int controls;
    private final double reserve;
    private final String data;
    private transient volatile Nodes nodes;

    /** Decoded node data; vertical is the first derivative along the ungridded vertical-acceleration axis. */
    private record Nodes(byte[] states, double[][] values, double[] headroom, double[][][] jacobian, double[][] vertical) {
    }

    /**
     * Interpolated trim at one demand. Channels are 0 pitch, 1 roll, 2+i fraction of control i. The gradient and
     * Hessian are exact derivatives of the C2 interpolant with respect to (speed, vertical speed, lateral
     * acceleration, longitudinal acceleration). {@code feasible} means every node that carries weight here is an
     * admitted trim and the demand lies inside the surveyed box; a node whose solve failed is unsolved and makes
     * the sample incomplete and infeasible. It says nothing about the demand itself: between admitted nodes a trim
     * can still be missing (a propeller's inflow corner), so the interpolant only seeds solves and feeds steady
     * references, and nothing is admitted on it. {@code margin} is interpolated headroom minus the reserve,
     * continuous across the feasibility boundary.
     */
    record Sample(double[] demand, double[] values, double[][] gradient, double[][][] hessian, double headroom,
                  double margin, boolean inside, boolean complete, boolean feasible, double[] vertical) {
        double pitch() {
            return values[0];
        }

        double roll() {
            return values[1];
        }

        double[] fractions() {
            double[] result = new double[values.length - 2];
            for (int control = 0; control < result.length; control++) {
                result[control] = Math.clamp(values[2 + control], 0, 1);
            }
            return result;
        }

        Quaterniond orientation(Vec3 forward) {
            return Trim.orientation(forward, pitch(), roll());
        }

        /** d(channel)/dt along a demand trajectory with rate {@code rate}. */
        double rate(int channel, double[] rate) {
            double result = 0;
            for (int axis = 0; axis < AXES; axis++) {
                result += gradient[channel][axis] * rate[axis];
            }
            return result;
        }

        /** d²(channel)/dt² along a demand trajectory: rate' H rate + gradient . acceleration. */
        double acceleration(int channel, double[] rate, double[] acceleration) {
            double result = 0;
            for (int row = 0; row < AXES; row++) {
                result += gradient[channel][row] * acceleration[row];
                for (int column = 0; column < AXES; column++) {
                    result += rate[row] * hessian[channel][row][column] * rate[column];
                }
            }
            return result;
        }

        /**
         * Body-frame angular velocity and acceleration of the trim attitude along a demand trajectory, relative to
         * the heading frame (a heading turn adds its own yaw rate). Returns {omega, alpha}.
         */
        Vec3[] bodyRates(Vec3 forward, double[] rate, double[] acceleration) {
            return TrimGrid.bodyRates(forward, roll(), rate(0, rate), rate(1, rate),
                acceleration(0, rate, acceleration), acceleration(1, rate, acceleration));
        }
    }

    /**
     * Body-frame angular velocity and acceleration of {@link Trim#orientation(Vec3, double, double)} for
     * given pitch and roll rates and accelerations (relative to the heading frame). Returns {omega, alpha}.
     */
    static Vec3[] bodyRates(Vec3 forward, double roll, double pitchRate, double rollRate, double pitchAcceleration,
                            double rollAcceleration) {
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        // q = R(right, pitch) R(forward, roll): omega_body = pitchRate * R(forward, -roll) right + rollRate * forward.
        Vec3 axis = CraftModel.vector(new Quaterniond().rotationAxis(-roll, forward.x, forward.y, forward.z)
            .transform(CraftModel.joml(right)));
        Vec3 omega = axis.scale(pitchRate).add(forward.scale(rollRate));
        Vec3 alpha = axis.scale(pitchAcceleration).add(forward.scale(rollAcceleration))
            .add(forward.cross(axis).scale(-pitchRate * rollRate));
        return new Vec3[] {omega, alpha};
    }

    private TrimGrid(double[][] axes, Vec3 forward, int controls, double reserve, Nodes nodes) {
        this.axes = copy(axes);
        this.forward = new double[] {forward.x, forward.y, forward.z};
        this.controls = controls;
        this.reserve = reserve;
        this.nodes = nodes;
        data = encode(nodes, controls);
    }

    static double[][] axes(Envelope.Settings settings, double gravity) {
        return axes(settings, gravity, settings.speedLimit());
    }

    static double[][] axes(Envelope.Settings settings, double gravity, double witnessedSpeed) {
        double limit = settings.speedLimit();
        // Initial numerical mesh: sixteen quadratically spaced samples, scaled by the model witness.
        double maximum = Math.min(limit, Math.max(0, witnessedSpeed));
        double[] speeds = maximum == 0 ? new double[] {0} : IntStream.range(0, 16)
            .mapToDouble(index -> maximum * index * index / (15.0 * 15)).toArray();
        double[] vertical = ladder(VERTICAL_SPEEDS, limit, true);
        // The attitude limit bounds every commanded maneuver: no procedure asks for more than g*tan(bank).
        double ceiling = gravity * Math.tan(Math.toRadians(settings.bankDegrees()));
        double[] scaled = Arrays.stream(ACCELERATIONS).map(value -> value * ceiling).toArray();
        double[] acceleration = ladder(scaled, Double.POSITIVE_INFINITY, true);
        return new double[][] {speeds, vertical, acceleration, acceleration.clone()};
    }

    private static double[] ladder(double[] base, double limit, boolean symmetric) {
        var values = new java.util.ArrayList<Double>();
        for (double value : base) {
            if (value < limit - 1.0e-9) {
                values.add(value);
            }
        }
        if (!symmetric && Double.isFinite(limit) && (values.isEmpty() || values.getLast() < limit - 1.0e-9)) {
            values.add(limit);
        }
        if (!symmetric) {
            return values.stream().mapToDouble(Double::doubleValue).toArray();
        }
        var result = new java.util.ArrayList<Double>();
        for (int index = values.size() - 1; index >= 0; index--) {
            result.add(-values.get(index));
        }
        result.add(0.0);
        result.addAll(values);
        return result.stream().mapToDouble(Double::doubleValue).toArray();
    }

    double[][] axes() {
        return copy(axes);
    }

    byte state(int node) {
        return nodes().states()[node];
    }

    Vec3 forward() {
        return new Vec3(forward[0], forward[1], forward[2]);
    }

    int size() {
        return IntStream.range(0, AXES).map(axis -> axes[axis].length).reduce(1, (a, b) -> a * b);
    }

    /** Node coordinates by flat index for the cooperative survey. */
    double[] coordinates(int node) {
        int[] index = unflatten(node);
        return new double[] {axes[0][index[0]], axes[1][index[1]], axes[2][index[2]], axes[3][index[3]]};
    }

    /** Freeze the final certified retrims together with their derivatives, keeping the original grid immutable. */
    TrimGrid retrimmed(Map<Integer, TrimSolve.Solution> replacements) {
        if (replacements.isEmpty()) {
            return this;
        }
        var original = nodes();
        byte[] states = original.states().clone();
        double[][] values = original.values().clone();
        double[] headroom = original.headroom().clone();
        double[][][] jacobian = original.jacobian().clone();
        double[][] vertical = original.vertical().clone();
        for (var entry : replacements.entrySet()) {
            int node = entry.getKey();
            var solution = entry.getValue();
            if (solution.jacobian() == null || solution.vertical() == null || !solution.admitted()) {
                throw new IllegalArgumentException("Incomplete certified retrim");
            }
            states[node] = ADMITTED;
            values[node] = solution.values();
            headroom[node] = solution.headroom();
            jacobian[node] = solution.jacobian();
            vertical[node] = solution.vertical();
        }
        return new TrimGrid(axes, forward(), controls, reserve,
            new Nodes(states, values, headroom, jacobian, vertical));
    }

    /** Fraction-space reserve admission, also used by synthesis after each fixed-point retrim. */
    static boolean within(double[] fractions, double[] lower, double[] upper) {
        if (fractions.length != lower.length || fractions.length != upper.length) {
            throw new IllegalArgumentException("Incorrect fraction reserve layout");
        }
        for (int input = 0; input < fractions.length; input++) {
            if (!Double.isFinite(fractions[input]) || !Double.isFinite(lower[input])
                    || !Double.isFinite(upper[input]) || lower[input] < 0 || upper[input] < 0
                    || fractions[input] < lower[input] || fractions[input] > 1 - upper[input]) {
                return false;
            }
        }
        return true;
    }

    Sample sample(double speed, double verticalSpeed, double lateral, double longitudinal) {
        return sample(new double[] {speed, verticalSpeed, lateral, longitudinal});
    }

    Sample sample(TrimSolve.Demand demand) {
        return sample(demand.coordinates(), demand.verticalAcceleration());
    }

    Sample sample(double[] demand) {
        return sample(demand, demand.length > AXES ? demand[AXES] : 0);
    }

    private Sample sample(double[] demand, double verticalAcceleration) {
        var data = nodes();
        int channels = 2 + controls;
        int[] base = new int[AXES];
        double[] t = new double[AXES];
        double[] width = new double[AXES];
        boolean inside = true;
        for (int axis = 0; axis < AXES; axis++) {
            double[] x = axes[axis];
            double value = demand[axis];
            inside &= value >= x[0] - 1.0e-9 && value <= x[x.length - 1] + 1.0e-9;
            if (x.length == 1) {
                base[axis] = 0;
                width[axis] = 1;
                t[axis] = 0;
                continue;
            }
            int index = 0;
            while (index < x.length - 2 && value >= x[index + 1]) {
                index++;
            }
            base[axis] = index;
            width[axis] = x[index + 1] - x[index];
            t[axis] = Math.clamp((value - x[index]) / width[axis], 0, 1);
        }
        double[] s = new double[AXES];
        double[] ds = new double[AXES];
        double[] dds = new double[AXES];
        for (int axis = 0; axis < AXES; axis++) {
            double u = t[axis];
            s[axis] = u * u * u * (10 - 15 * u + 6 * u * u);
            ds[axis] = 30 * u * u * (1 - u) * (1 - u) / width[axis];
            dds[axis] = 60 * u * (1 - u) * (1 - 2 * u) / (width[axis] * width[axis]);
        }
        double total = 0;
        double[] totalGradient = new double[AXES];
        double[][] totalHessian = new double[AXES][AXES];
        double[] sum = new double[channels];
        double[] sumVertical = new double[channels];
        double[][] sumGradient = new double[channels][AXES];
        double[][][] sumHessian = new double[channels][AXES][AXES];
        double headroom = 0;
        boolean complete = true;
        boolean admitted = true;
        int fallback = -1;
        double fallbackWeight = -1;
        for (int corner = 0; corner < (1 << AXES); corner++) {
            int[] index = new int[AXES];
            boolean valid = true;
            for (int axis = 0; axis < AXES; axis++) {
                index[axis] = base[axis] + ((corner >> axis) & 1);
                valid &= index[axis] < axes[axis].length;
            }
            if (!valid) {
                continue;
            }
            // Tensor weight and its exact first and second derivatives.
            double weight = 1;
            double[] factor = new double[AXES];
            double[] slope = new double[AXES];
            double[] bend = new double[AXES];
            for (int axis = 0; axis < AXES; axis++) {
                boolean high = ((corner >> axis) & 1) == 1;
                factor[axis] = axes[axis].length == 1 ? 1 : high ? s[axis] : 1 - s[axis];
                slope[axis] = axes[axis].length == 1 ? 0 : high ? ds[axis] : -ds[axis];
                bend[axis] = axes[axis].length == 1 ? 0 : high ? dds[axis] : -dds[axis];
                weight *= factor[axis];
            }
            int node = flatten(index);
            if (data.states()[node] != SOLVED && data.states()[node] != ADMITTED) {
                if (weight > 1.0e-12) {
                    complete = false;
                }
                continue;
            }
            if (weight > fallbackWeight) {
                fallbackWeight = weight;
                fallback = node;
            }
            if (weight > 1.0e-12 && data.states()[node] != ADMITTED) {
                admitted = false;
            }
            double[] gradient = new double[AXES];
            double[][] hessian = new double[AXES][AXES];
            for (int row = 0; row < AXES; row++) {
                gradient[row] = slope[row];
                hessian[row][row] = bend[row];
                for (int axis = 0; axis < AXES; axis++) {
                    if (axis != row) {
                        gradient[row] *= factor[axis];
                        hessian[row][row] *= factor[axis];
                    }
                }
                for (int column = row + 1; column < AXES; column++) {
                    double value = slope[row] * slope[column];
                    for (int axis = 0; axis < AXES; axis++) {
                        if (axis != row && axis != column) {
                            value *= factor[axis];
                        }
                    }
                    hessian[row][column] = value;
                    hessian[column][row] = value;
                }
            }
            total += weight;
            headroom += weight * data.headroom()[node];
            for (int row = 0; row < AXES; row++) {
                totalGradient[row] += gradient[row];
                for (int column = 0; column < AXES; column++) {
                    totalHessian[row][column] += hessian[row][column];
                }
            }
            double[] delta = new double[AXES];
            for (int axis = 0; axis < AXES; axis++) {
                delta[axis] = demand[axis] - axes[axis][index[axis]];
            }
            double[][][] curvature = curvature(data, index);
            for (int channel = 0; channel < channels; channel++) {
                double[] jacobian = data.jacobian()[node][channel];
                double[][] second = curvature[channel];
                // Local quadratic model of this node, its gradient and Hessian at the query.
                double model = data.values()[node][channel] + verticalAcceleration * data.vertical()[node][channel];
                sumVertical[channel] += weight * data.vertical()[node][channel];
                double[] modelGradient = jacobian.clone();
                for (int row = 0; row < AXES; row++) {
                    model += jacobian[row] * delta[row];
                    for (int column = 0; column < AXES; column++) {
                        model += 0.5 * delta[row] * second[row][column] * delta[column];
                        modelGradient[row] += second[row][column] * delta[column];
                    }
                }
                sum[channel] += weight * model;
                for (int row = 0; row < AXES; row++) {
                    sumGradient[channel][row] += gradient[row] * model + weight * modelGradient[row];
                    for (int column = 0; column < AXES; column++) {
                        sumHessian[channel][row][column] += hessian[row][column] * model
                            + gradient[row] * modelGradient[column] + modelGradient[row] * gradient[column]
                            + weight * second[row][column];
                    }
                }
            }
        }
        if (fallback < 0) {
            return null;
        }
        if (total <= 1.0e-9) {
            // Only zero-weight corners are solved: hold the nearest one's linear model.
            int[] index = unflatten(fallback);
            double[] values = data.values()[fallback].clone();
            double[][] gradient = copy(data.jacobian()[fallback]);
            for (int channel = 0; channel < channels; channel++) {
                for (int axis = 0; axis < AXES; axis++) {
                    values[channel] += gradient[channel][axis] * (demand[axis] - axes[axis][index[axis]]);
                }
            }
            for (int channel = 0; channel < channels; channel++) {
                values[channel] += verticalAcceleration * data.vertical()[fallback][channel];
            }
            double room = data.headroom()[fallback];
            return new Sample(demand.clone(), values, gradient, new double[channels][AXES][AXES], room,
                room - reserve, inside, false, false, data.vertical()[fallback].clone());
        }
        // Quotient rule; with every corner present the weights sum to one and this is the plain blend.
        double[] values = new double[channels];
        double[][] gradient = new double[channels][AXES];
        double[][][] hessian = new double[channels][AXES][AXES];
        for (int channel = 0; channel < channels; channel++) {
            double value = sum[channel] / total;
            values[channel] = value;
            for (int row = 0; row < AXES; row++) {
                gradient[channel][row] = (sumGradient[channel][row] - value * totalGradient[row]) / total;
            }
            for (int row = 0; row < AXES; row++) {
                for (int column = 0; column < AXES; column++) {
                    hessian[channel][row][column] = (sumHessian[channel][row][column]
                        - gradient[channel][row] * totalGradient[column]
                        - totalGradient[row] * gradient[channel][column]
                        - value * totalHessian[row][column]) / total;
                }
            }
        }
        for (int channel = 0; channel < channels; channel++) {
            sumVertical[channel] /= total;
        }
        double room = headroom / total;
        return new Sample(demand.clone(), values, gradient, hessian, room, room - reserve, inside, complete,
            inside && complete && admitted, sumVertical);
    }

    /** Second derivatives of a node: symmetrized differences of the neighbours' exact Jacobians. */
    private double[][][] curvature(Nodes data, int[] index) {
        int channels = 2 + controls;
        double[][][] derivative = new double[channels][AXES][AXES];
        int node = flatten(index);
        for (int axis = 0; axis < AXES; axis++) {
            double[] x = axes[axis];
            int lower = index[axis] - 1;
            int upper = index[axis] + 1;
            double[][] below = null;
            double[][] above = null;
            if (lower >= 0) {
                index[axis] = lower;
                int neighbour = flatten(index);
                below = data.states()[neighbour] != SOLVED && data.states()[neighbour] != ADMITTED
                    ? null : data.jacobian()[neighbour];
            }
            if (upper < x.length) {
                index[axis] = upper;
                int neighbour = flatten(index);
                above = data.states()[neighbour] != SOLVED && data.states()[neighbour] != ADMITTED
                    ? null : data.jacobian()[neighbour];
            }
            index[axis] = upper - 1;
            double[][] center = data.jacobian()[node];
            double here = x[index[axis]];
            for (int channel = 0; channel < channels; channel++) {
                for (int column = 0; column < AXES; column++) {
                    double value = 0;
                    if (below != null && above != null) {
                        double left = here - x[lower];
                        double right = x[upper] - here;
                        value = (left * left * (above[channel][column] - center[channel][column])
                            + right * right * (center[channel][column] - below[channel][column]))
                            / (left * right * (left + right));
                    } else if (above != null) {
                        value = (above[channel][column] - center[channel][column]) / (x[upper] - here);
                    } else if (below != null) {
                        value = (center[channel][column] - below[channel][column]) / (here - x[lower]);
                    }
                    derivative[channel][axis][column] = value;
                }
            }
        }
        for (int channel = 0; channel < channels; channel++) {
            for (int row = 0; row < AXES; row++) {
                for (int column = row + 1; column < AXES; column++) {
                    double value = (derivative[channel][row][column] + derivative[channel][column][row]) / 2;
                    derivative[channel][row][column] = value;
                    derivative[channel][column][row] = value;
                }
            }
        }
        return derivative;
    }

    private int flatten(int[] index) {
        int result = 0;
        for (int axis = 0; axis < AXES; axis++) {
            result = result * axes[axis].length + index[axis];
        }
        return result;
    }

    private int[] unflatten(int node) {
        int[] index = new int[AXES];
        for (int axis = AXES - 1; axis >= 0; axis--) {
            index[axis] = node % axes[axis].length;
            node /= axes[axis].length;
        }
        return index;
    }

    private Nodes nodes() {
        var value = nodes;
        if (value == null) {
            value = decode(data, size(), controls);
            nodes = value;
        }
        return value;
    }

    /** Validates persisted data against the airframe it is loaded for. */
    void validate(int expectedControls) {
        if (controls != expectedControls || axes == null || axes.length != AXES || forward == null
                || forward.length != 3 || !Double.isFinite(reserve) || reserve <= 0 || reserve >= 1) {
            throw new IllegalArgumentException("Inconsistent trim grid");
        }
        for (double[] axis : axes) {
            if (axis == null || axis.length == 0) {
                throw new IllegalArgumentException("Inconsistent trim grid");
            }
            for (int index = 0; index < axis.length; index++) {
                if (!Double.isFinite(axis[index]) || index > 0 && axis[index] <= axis[index - 1]) {
                    throw new IllegalArgumentException("Inconsistent trim grid");
                }
            }
        }
        nodes();
    }

    // Encoding: one state byte per node, then for each solved node float32 values and headroom followed by a
    // float32 vertical-acceleration derivatives and float16 Jacobian, byte-plane shuffled, deflated and base64
    // encoded. Values keep force balance to float precision; derivatives
    // only shape the interpolant between nodes, where three significant digits are far below its own error.
    private static String encode(Nodes nodes, int controls) {
        int channels = 2 + controls;
        int solved = 0;
        for (byte state : nodes.states()) {
            solved += state == SOLVED || state == ADMITTED ? 1 : 0;
        }
        var buffer = ByteBuffer.allocate(nodes.states().length + solved * record(channels));
        buffer.put(nodes.states());
        for (int node = 0; node < nodes.states().length; node++) {
            if (nodes.states()[node] != SOLVED && nodes.states()[node] != ADMITTED) {
                continue;
            }
            for (double value : nodes.values()[node]) {
                buffer.putFloat((float) value);
            }
            buffer.putFloat((float) nodes.headroom()[node]);
            for (double value : nodes.vertical()[node]) {
                buffer.putFloat((float) value);
            }
            for (double[] row : nodes.jacobian()[node]) {
                for (double value : row) {
                    buffer.putShort(Float.floatToFloat16((float) value));
                }
            }
        }
        var deflater = new Deflater(Deflater.BEST_COMPRESSION);
        deflater.setInput(shuffle(buffer.array(), nodes.states().length, solved, record(channels), true));
        deflater.finish();
        var output = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        while (!deflater.finished()) {
            output.write(chunk, 0, deflater.deflate(chunk));
        }
        deflater.end();
        return Base64.getEncoder().encodeToString(output.toByteArray());
    }

    private static Nodes decode(String data, int size, int controls) {
        if (data == null) {
            throw new IllegalArgumentException("Missing trim grid data");
        }
        int channels = 2 + controls;
        byte[] bytes;
        try {
            var inflater = new Inflater();
            inflater.setInput(Base64.getDecoder().decode(data));
            var output = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            while (!inflater.finished()) {
                int count = inflater.inflate(chunk);
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IllegalArgumentException("Truncated trim grid data");
                }
                output.write(chunk, 0, count);
            }
            inflater.end();
            bytes = output.toByteArray();
        } catch (DataFormatException | IllegalArgumentException exception) {
            throw new IllegalArgumentException("Damaged trim grid data", exception);
        }
        int solved = 0;
        for (int node = 0; node < Math.min(size, bytes.length); node++) {
            solved += bytes[node] == SOLVED || bytes[node] == ADMITTED ? 1 : 0;
        }
        if (bytes.length != size + (long) solved * record(channels)) {
            throw new IllegalArgumentException("Damaged trim grid data");
        }
        var buffer = ByteBuffer.wrap(shuffle(bytes, size, solved, record(channels), false));
        byte[] states = new byte[size];
        buffer.get(states);
        double[][] values = new double[size][];
        double[] headroom = new double[size];
        double[][][] jacobian = new double[size][][];
        double[][] vertical = new double[size][];
        int record = record(channels);
        for (int node = 0; node < size; node++) {
            if (states[node] == UNSOLVED || states[node] == FAILED || states[node] == NO_SEED) {
                continue;
            }
            if (states[node] != SOLVED && states[node] != ADMITTED || buffer.remaining() < record) {
                throw new IllegalArgumentException("Damaged trim grid data");
            }
            values[node] = new double[channels];
            for (int channel = 0; channel < channels; channel++) {
                values[node][channel] = buffer.getFloat();
            }
            headroom[node] = buffer.getFloat();
            vertical[node] = new double[channels];
            for (int channel = 0; channel < channels; channel++) {
                vertical[node][channel] = buffer.getFloat();
            }
            jacobian[node] = new double[channels][AXES];
            for (int channel = 0; channel < channels; channel++) {
                for (int axis = 0; axis < AXES; axis++) {
                    jacobian[node][channel][axis] = Float.float16ToFloat(buffer.getShort());
                }
            }
            if (!Arrays.stream(values[node]).allMatch(Double::isFinite) || !Double.isFinite(headroom[node])
                    || !Arrays.stream(vertical[node]).allMatch(Double::isFinite)
                    || !Arrays.stream(jacobian[node]).flatMapToDouble(Arrays::stream).allMatch(Double::isFinite)) {
                throw new IllegalArgumentException("Damaged trim grid data");
            }
        }
        if (buffer.hasRemaining()) {
            throw new IllegalArgumentException("Damaged trim grid data");
        }
        return new Nodes(states, values, headroom, jacobian, vertical);
    }

    private static int record(int channels) {
        return (2 * channels + 1) * 4 + channels * AXES * 2;
    }

    /**
     * Byte-plane shuffle of the fixed-size node records: byte k of every record is stored together. Neighbouring
     * nodes hold similar trims, so sign and exponent planes become long runs that deflate well.
     */
    static byte[] shuffle(byte[] data, int offset, int records, int length, boolean forward) {
        byte[] result = data.clone();
        for (int record = 0; record < records; record++) {
            for (int index = 0; index < length; index++) {
                int packed = offset + record * length + index;
                int planar = offset + index * records + record;
                if (forward) {
                    result[planar] = data[packed];
                } else {
                    result[packed] = data[planar];
                }
            }
        }
        return result;
    }

    private static double[][] copy(double[][] values) {
        double[][] result = new double[values.length][];
        for (int index = 0; index < values.length; index++) {
            result[index] = values[index].clone();
        }
        return result;
    }

    @Override
    public String toString() {
        return "trimGrid[axes=" + Arrays.stream(axes).map(axis -> String.valueOf(axis.length))
            .reduce((a, b) -> a + "x" + b).orElse("") + ",bytes=" + data.length() + "]";
    }

    /**
     * Cooperative survey. Nodes are visited from hover outward (speed, then |vertical speed|, |longitudinal|,
     * |lateral|), each warm-started from the first-order prediction of an admitted, already solved neighbour,
     * so most solves converge in one or two Newton steps. Nodes with no admitted earlier neighbour lie beyond
     * the boundary and are not solved, which keeps exactly one layer of solved-but-inadmissible nodes outside
     * the feasible region (smooth data up to the boundary) and bounds the work. The zero-acceleration,
     * level-flight line is always attempted, from a cold start when necessary, so forward-flight-only
     * airframes are covered too. Each step is one model-part evaluation, Newton step or reserve corner.
     */
    static final class Survey {
        private final CraftModel model;
        private final Vec3 origin;
        private final CraftModel.Environment environment;
        private final Envelope.Settings settings;
        private final double[][] axes;
        private final int[] order;
        private final int[] rank;
        private final int[] center = new int[AXES];
        private final byte[] states;
        private final double[][] values;
        private final double[] headroom;
        private final double[][][] jacobian;
        private final double[][] vertical;
        private final TrimGrid shape;
        private int cursor;
        private TrimSolve solve;
        private boolean coldRetry;
        private long work;
        private int solves;
        private int colds;
        private int failures;
        private TrimGrid result;

        Survey(CraftModel model, Vec3 origin, CraftModel.Environment environment,
               Envelope.Settings settings, double witnessedSpeed) {
            this(model, origin, environment, settings,
                TrimGrid.axes(settings, environment.gravity().apply(origin).length(), witnessedSpeed)[0]);
        }

        Survey(CraftModel model, Vec3 origin, CraftModel.Environment environment,
               Envelope.Settings settings, double[] speeds) {
            this.model = model;
            this.origin = origin;
            this.environment = environment;
            this.settings = settings;
            axes = TrimGrid.axes(settings, environment.gravity().apply(origin).length(),
                speeds[speeds.length - 1]);
            axes[0] = speeds.clone();
            int size = Arrays.stream(axes).mapToInt(axis -> axis.length).reduce(1, (a, b) -> a * b);
            states = new byte[size];
            values = new double[size][];
            headroom = new double[size];
            jacobian = new double[size][][];
            vertical = new double[size][];
            for (int axis = 0; axis < AXES; axis++) {
                center[axis] = nearestZero(axes[axis]);
            }
            shape = new TrimGrid(axes, model.forward(), model.points().size(), settings.reserve(),
                new Nodes(new byte[size], new double[size][], new double[size], new double[size][][],
                    new double[size][]));
            order = IntStream.range(0, size).boxed().sorted(Comparator.comparingInt((Integer node) -> key(node, 0))
                .thenComparingInt(node -> key(node, 1)).thenComparingInt(node -> key(node, 3))
                .thenComparingInt(node -> key(node, 2)).thenComparingInt(node -> node)).mapToInt(Integer::intValue)
                .toArray();
            rank = new int[size];
            for (int position = 0; position < size; position++) {
                rank[order[position]] = position;
            }
        }

        private int key(int node, int axis) {
            return Math.abs(shape.unflatten(node)[axis] - center[axis]);
        }

        private static int nearestZero(double[] axis) {
            int best = 0;
            for (int index = 1; index < axis.length; index++) {
                if (Math.abs(axis[index]) < Math.abs(axis[best])) {
                    best = index;
                }
            }
            return best;
        }

        boolean step() {
            if (result != null) {
                return true;
            }
            work++;
            if (cursor == order.length) {
                result = new TrimGrid(axes, model.forward(), model.points().size(), settings.reserve(),
                    new Nodes(states, values, headroom, jacobian, vertical));
                return true;
            }
            int node = order[cursor];
            if (solve == null) {
                int seed = seed(node);
                int[] index = shape.unflatten(node);
                boolean line = index[1] == center[1] && index[2] == center[2] && index[3] == center[3];
                if (seed < 0 && !line) {
                    states[node] = NO_SEED;
                    cursor++;
                    return false;
                }
                var demand = TrimSolve.Demand.of(shape.coordinates(node));
                solve = new TrimSolve(model, environment, settings, origin, demand,
                    seed < 0 ? null : predict(seed, demand.coordinates())).derivatives().admission();
                coldRetry = seed >= 0 && line;
                solves++;
                colds += seed < 0 ? 1 : 0;
                return false;
            }
            if (!solve.step()) {
                return false;
            }
            var solution = solve.solution();
            if (solution == null || solution.jacobian() == null) {
                failures++;
                states[node] = FAILED;
                if (coldRetry) {
                    coldRetry = false;
                    solve = new TrimSolve(model, environment, settings, origin,
                        TrimSolve.Demand.of(shape.coordinates(node)), null).derivatives().admission();
                    solves++;
                    colds++;
                    return false;
                }
            } else {
                states[node] = solution.admitted() ? ADMITTED : SOLVED;
                values[node] = solution.values();
                headroom[node] = solution.headroom();
                jacobian[node] = solution.jacobian();
                vertical[node] = solution.vertical();
            }
            solve = null;
            cursor++;
            return false;
        }

        /** An admitted neighbour visited earlier; the one toward hover along the outermost axis first. */
        private int seed(int node) {
            int[] index = shape.unflatten(node);
            int best = -1;
            for (int axis : new int[] {2, 3, 1, 0}) {
                for (int direction : new int[] {-1, 1}) {
                    int[] neighbour = index.clone();
                    neighbour[axis] += direction;
                    if (neighbour[axis] < 0 || neighbour[axis] >= axes[axis].length) {
                        continue;
                    }
                    int candidate = shape.flatten(neighbour);
                    if (rank[candidate] < rank[node] && states[candidate] == ADMITTED) {
                        best = candidate;
                    }
                }
                if (best >= 0) {
                    return best;
                }
            }
            return -1;
        }

        private TrimSolve.Guess predict(int seed, double[] demand) {
            double[] from = shape.coordinates(seed);
            double[] value = values[seed].clone();
            for (int channel = 0; channel < value.length; channel++) {
                for (int axis = 0; axis < AXES; axis++) {
                    value[channel] += jacobian[seed][channel][axis] * (demand[axis] - from[axis]);
                }
            }
            return new TrimSolve.Guess(value[0], value[1], Arrays.copyOfRange(value, 2, value.length));
        }

        TrimGrid result() {
            if (result == null) {
                throw new IllegalStateException("Trim grid survey is incomplete");
            }
            return result;
        }

        long work() {
            return work;
        }

        String diagnostics() {
            int solved = 0;
            int admitted = 0;
            for (byte state : states) {
                solved += state == SOLVED || state == ADMITTED ? 1 : 0;
                admitted += state == ADMITTED ? 1 : 0;
            }
            return "nodes=" + states.length + ",solved=" + solved + ",admitted=" + admitted + ",solves=" + solves
                + ",cold=" + colds + ",failed=" + failures + ",work=" + work;
        }
    }
}
