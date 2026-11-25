package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** Numerical derivatives of the actual discrete model, including spool and command delays. */
final class Linearization {
    /**
     * The state layout every mapping uses: position, velocity, body rotation vector and body angular velocity as
     * physical error coordinates, disturbed by a world force and a body torque; actuator and delay states follow.
     */
    static final Layout LAYOUT = Layout.RIGID_BODY;
    /** Minecraft's twenty physics ticks per second. */
    static final double TICK = 0.05;

    private Linearization() {
    }

    /**
     * The linearized {@code plant} and the enclosures the certificate needs: the input derivative at the lower and
     * upper rounded level ({@code minus}, {@code plus}), the residual and cross terms, and the state and control
     * half-widths the derivatives were taken over.
     */
    record Result(Plant plant, double[][] minus, double[][] plus, double[] residual, double[] cross,
                  double[] halfWidth, double[] controlWidth) {
        double[][] a() {
            return plant.a();
        }

        double[][] b() {
            return plant.b();
        }

        double[][] e() {
            return plant.e();
        }
    }

    static final class Mapping {
        private final CraftModel model;
        private final CraftModel.Environment environment;
        private final CraftModel.State nominal;
        private final List<double[]> targets;
        private final double[] fractions;
        private final double heading;
        private final double nextHeading;
        private final int[] actuatorOffsets;
        private final int[] delayOffsets;
        private final int[] chainLengths;
        private final int[] delayShifts;
        private final int size;
        private final CraftModel.Simulation baseline;

        Mapping(CraftModel model, CraftModel.Environment environment, CraftModel.State nominal,
                double[] fractions, double heading, double headingRate) {
            this(model, environment, nominal, fractions, heading, headingRate, null, 0);
        }

        /** Shared delay coordinates compare the measured one-tick uncertainty in the same state layout. */
        Mapping(CraftModel model, CraftModel.Environment environment, CraftModel.State nominal,
                double[] fractions, double heading, double headingRate, int[] chainLengths, int delayShift) {
            this(model, environment, nominal, fractions, heading, headingRate, chainLengths, delayShift, -1);
        }

        Mapping(CraftModel model, CraftModel.Environment environment, CraftModel.State nominal,
                double[] fractions, double heading, double headingRate, int[] chainLengths, int delayShift,
                int variedPoint) {
            this.model = model;
            delayShifts = new int[fractions.length];
            for (int point = 0; point < fractions.length; point++) {
                delayShifts[point] = variedPoint < 0 || point == variedPoint ? delayShift : 0;
            }
            this.chainLengths = chainLengths == null ? model.points().stream()
                .mapToInt(point -> Math.max(0, point.delayTicks() - 1)).toArray() : chainLengths.clone();
            this.environment = environment;
            this.nominal = nominal;
            this.fractions = fractions.clone();
            this.heading = heading;
            nextHeading = heading + headingRate * TICK;
            targets = model.targetsContinuous(fractions, nominal);
            actuatorOffsets = new int[targets.size()];
            int offset = LAYOUT.states();
            for (int part = 0; part < targets.size(); part++) {
                actuatorOffsets[part] = offset;
                offset += targets.get(part).length;
            }
            delayOffsets = new int[fractions.length];
            for (int point = 0; point < fractions.length; point++) {
                delayOffsets[point] = offset;
                offset += this.chainLengths[point];
            }
            size = offset;
            baseline = model.tickContinuous(nominal, targets, fractions, environment);
        }

        int size() {
            return size;
        }

        /** F(x,u)-F(0,u*), with the next error expressed in the next reference's heading frame. */
        double[] apply(double[] error, double[] input, double[] disturbance) {
            if (error.length != size || input.length != fractions.length || disturbance.length != LAYOUT.disturbances()) {
                throw new IllegalArgumentException("Incorrect linearization layout");
            }
            Vec3 rotation = vector(error, 6);
            Quaterniond orientation = new Quaterniond(nominal.orientation());
            double angle = rotation.length();
            if (angle > 0) {
                orientation.mul(new Quaterniond().rotationAxis(angle, rotation.x / angle,
                    rotation.y / angle, rotation.z / angle));
            }
            var body = new CraftModel.State(nominal.position().add(world(vector(error, 0), heading)), orientation,
                nominal.velocity().add(world(vector(error, 3), heading)),
                nominal.angularVelocity().add(vector(error, 9)));
            List<double[]> actuators = new ArrayList<>();
            for (int part = 0; part < targets.size(); part++) {
                double[] state = targets.get(part).clone();
                for (int component = 0; component < state.length; component++) {
                    state[component] += error[actuatorOffsets[part] + component];
                }
                actuators.add(state);
            }
            double[] delayed = new double[input.length];
            double[] result = new double[size];
            for (int point = 0; point < input.length; point++) {
                int length = chainLengths[point];
                int delay = Math.max(0, model.points().get(point).delayTicks() - 1 + delayShifts[point]);
                if (delay > length) {
                    throw new IllegalArgumentException("Delay exceeds shared layout");
                }
                int offset = delayOffsets[point];
                delayed[point] = delay == 0 ? input[point] : fractions[point] + error[offset + length - delay];
                for (int tap = 0; tap < length; tap++) {
                    result[offset + tap] = tap + 1 == length ? input[point] - fractions[point]
                        : error[offset + tap + 1];
                }
            }
            var next = model.tickContinuous(body, actuators, delayed, environment,
                new CraftModel.Wrench(vector(disturbance, 0), vector(disturbance, 3)));
            put(result, 0, local(next.state().position().subtract(baseline.state().position()), nextHeading));
            put(result, 3, local(next.state().velocity().subtract(baseline.state().velocity()), nextHeading));
            put(result, 6, logarithm(new Quaterniond(baseline.state().orientation()).conjugate()
                .mul(next.state().orientation())));
            put(result, 9, next.state().angularVelocity().subtract(baseline.state().angularVelocity()));
            for (int part = 0; part < targets.size(); part++) {
                for (int component = 0; component < targets.get(part).length; component++) {
                    result[actuatorOffsets[part] + component] = next.actuators().get(part)[component]
                        - baseline.actuators().get(part)[component];
                }
            }
            return result;
        }

        /** Constant drift between uncertainty endpoints, in the nominal next heading coordinates. */
        double[] offsetFrom(Mapping reference) {
            double[] result = new double[size];
            put(result, 0, local(baseline.state().position().subtract(reference.baseline.state().position()),
                reference.nextHeading));
            put(result, 3, local(baseline.state().velocity().subtract(reference.baseline.state().velocity()),
                reference.nextHeading));
            put(result, 6, logarithm(new Quaterniond(reference.baseline.state().orientation()).conjugate()
                .mul(baseline.state().orientation())));
            put(result, 9, baseline.state().angularVelocity().subtract(reference.baseline.state().angularVelocity()));
            for (int part = 0; part < targets.size(); part++) {
                for (int component = 0; component < targets.get(part).length; component++) {
                    result[actuatorOffsets[part] + component] = baseline.actuators().get(part)[component]
                        - reference.baseline.actuators().get(part)[component];
                }
            }
            return result;
        }

        /** Assemble the measured augmented error, with command history ordered oldest to newest as in tick. */
        double[] error(CraftModel.Simulation current) {
            double[] result = new double[size];
            put(result, 0, local(current.state().position().subtract(nominal.position()), heading));
            put(result, 3, local(current.state().velocity().subtract(nominal.velocity()), heading));
            put(result, 6, logarithm(new Quaterniond(nominal.orientation()).conjugate()
                .mul(current.state().orientation())));
            put(result, 9, current.state().angularVelocity().subtract(nominal.angularVelocity()));
            for (int part = 0; part < targets.size(); part++) {
                for (int component = 0; component < targets.get(part).length; component++) {
                    result[actuatorOffsets[part] + component] = current.actuators().get(part)[component]
                        - targets.get(part)[component];
                }
            }
            for (int point = 0; point < fractions.length; point++) {
                for (int tap = 0; tap < chainLengths[point]; tap++) {
                    int index = current.inputHistory().size() - chainLengths[point] + tap;
                    result[delayOffsets[point] + tap] = index < 0 ? 0
                        : current.inputHistory().get(index)[point] / 15.0 - fractions[point];
                }
            }
            return result;
        }

        /** A delay tap is a recorded integer level, intersected with the enclosing certificate box. */
        int[] stateLevels(int axis, double width) {
            for (int point = 0; point < fractions.length; point++) {
                if (axis >= delayOffsets[point] && axis < delayOffsets[point] + chainLengths[point]) {
                    double levels = ControlCurve.LEVELS - 1;
                    int low = (int) Math.ceil(Math.nextDown(Math.max(0,
                        Math.nextDown(fractions[point] - width)) * levels));
                    int high = (int) Math.floor(Math.nextUp(Math.min(1,
                        Math.nextUp(fractions[point] + width)) * levels));
                    return low <= high ? new int[] {point, low, high} : null;
                }
            }
            return null;
        }

        double stateWidth(int axis, double width, boolean positive) {
            int[] range = stateLevels(axis, width);
            if (range != null) {
                double level = range[positive ? 2 : 1] / (double) (ControlCurve.LEVELS - 1);
                // Include the nominal origin as well, even when all legal levels lie on one side of it.
                return Math.max(0, positive ? level - fractions[range[0]] : fractions[range[0]] - level);
            }
            for (int point = 0; point < fractions.length; point++) {
                if (axis >= delayOffsets[point] && axis < delayOffsets[point] + chainLengths[point]) {
                    // The initial roundoff box may contain no integer level; initialize its continuous derivative.
                    return Math.min(width, positive ? 1 - fractions[point] : fractions[point]);
                }
            }
            return width;
        }

        double stateStep(int axis, double width) {
            double step = Math.min(stateWidth(axis, width, true), stateWidth(axis, width, false));
            if (step > 0) {
                for (int point = 0; point < fractions.length; point++) {
                    if (axis >= delayOffsets[point] && axis < delayOffsets[point] + chainLengths[point]
                            && step < Math.ulp((float) fractions[point])) {
                        step = 0; // A reconstructed level can coincide with the trim to storage resolution.
                    }
                }
                if (step > 0) {
                    return step;
                }
            }
            for (int point = 0; point < fractions.length; point++) {
                if (axis >= delayOffsets[point] && axis < delayOffsets[point] + chainLengths[point]) {
                    double extent = Math.max(stateWidth(axis, width, true), stateWidth(axis, width, false));
                    return Math.min(extent > 0 ? extent : width,
                        Math.min(fractions[point], 1 - fractions[point]));
                }
            }
            return width;
        }

        double[] fractions() {
            return fractions.clone();
        }
    }

    /** Each step computes one finite-difference column; joint control residuals are separate steps. */
    static final class Synthesis {
        private final Mapping mapping;
        private final double[] half;
        private final double[] control;
        private final double[] disturbance;
        private final double[][] a;
        private final double[][] b;
        private final double[][] minus;
        private final double[][] plus;
        private final double[][] e;
        private final double[] residual;
        private final double[] cross;
        private double[] roundedLower;
        private double[] roundedUpper;
        private int[] roundedMinimum;
        private int[] roundedMaximum;
        private int column;

        Synthesis(Mapping mapping, double[] halfWidth, double[] controlWidth, double[] disturbanceWidth) {
            this.mapping = mapping;
            half = halfWidth.clone();
            control = controlWidth.clone();
            disturbance = disturbanceWidth.clone();
            if (half.length != mapping.size() || control.length != mapping.fractions.length
                    || disturbance.length != LAYOUT.disturbances()) {
                throw new IllegalArgumentException("Incorrect derivative widths");
            }
            for (double width : half) {
                if (!(width > 0) || !Double.isFinite(width)) {
                    throw new IllegalArgumentException("Positive finite state widths required");
                }
            }
            for (int input = 0; input < control.length; input++) {
                control[input] = Math.max(control[input], 1.0 / 15); // At least one redstone level.
            }
            for (double width : disturbance) {
                if (!(width > 0) || !Double.isFinite(width)) {
                    throw new IllegalArgumentException("Positive finite wrench widths required");
                }
            }
            a = new double[half.length][half.length];
            b = new double[half.length][control.length];
            minus = new double[half.length][control.length];
            plus = new double[half.length][control.length];
            e = new double[half.length][LAYOUT.disturbances()];
            residual = new double[half.length];
            cross = new double[half.length];
        }

        /** Probe the applied levels reachable from the certified pre-round command interval. */
        Synthesis roundedInputs(double[] reserve) {
            roundedLower = new double[control.length];
            roundedUpper = new double[control.length];
            roundedMinimum = new int[control.length];
            roundedMaximum = new int[control.length];
            double levels = ControlCurve.LEVELS - 1;
            for (int input = 0; input < control.length; input++) {
                double fraction = mapping.fractions[input];
                int[] range = appliedLevels(input, reserve[input]);
                roundedMinimum[input] = range[0];
                roundedMaximum[input] = range[1];
                roundedLower[input] = fraction - range[0] / levels;
                roundedUpper[input] = range[1] / levels - fraction;
                control[input] = Math.max(roundedLower[input], roundedUpper[input]);
            }
            return this;
        }

        boolean coversRoundedInputs(double[] reserve) {
            for (int input = 0; input < control.length; input++) {
                int[] range = appliedLevels(input, reserve[input]);
                if (range[0] < roundedMinimum[input] || range[1] > roundedMaximum[input]) {
                    return false;
                }
            }
            return true;
        }

        private int[] appliedLevels(int input, double reserve) {
            double fraction = mapping.fractions[input];
            double levels = ControlCurve.LEVELS - 1;
            // Nearest-level rounding: include both possible tie choices and round every operation outwards.
            int low = (int) Math.max(0, Math.ceil(Math.nextDown(
                Math.nextDown(Math.nextDown(fraction - reserve) * levels) - 0.5)));
            int high = (int) Math.min(levels, Math.floor(Math.nextUp(
                Math.nextUp(Math.nextUp(fraction + reserve) * levels) + 0.5)));
            return new int[] {low, high};
        }

        boolean step() {
            int total = half.length + control.length + LAYOUT.disturbances();
            if (column >= total + 2) { // Joint upper and lower corners in addition to individual derivatives.
                return true;
            }
            if (column < half.length) {
                state(column);
            } else if (column < half.length + control.length) {
                input(column - half.length);
            } else if (column < total) {
                wrench(column - half.length - control.length);
            } else {
                joint(column == total ? -1 : 1);
            }
            column++;
            return column == total + 2;
        }

        private void state(int axis) {
            double[] x = new double[half.length];
            double upper = mapping.stateWidth(axis, half[axis], true);
            double lower = mapping.stateWidth(axis, half[axis], false);
            double step = mapping.stateStep(axis, half[axis]);
            x[axis] = step;
            double[] positive = mapping.apply(x, mapping.fractions, new double[LAYOUT.disturbances()]);
            x[axis] = -step;
            double[] negative = mapping.apply(x, mapping.fractions, new double[LAYOUT.disturbances()]);
            for (int row = 0; row < half.length; row++) {
                a[row][axis] = (positive[row] - negative[row]) / (2 * step);
            }
            // Keep a centered derivative. An unequal-endpoint secant can hide an interior curvature residual.
            if (upper != step) {
                x[axis] = upper;
                positive = mapping.apply(x, mapping.fractions, new double[LAYOUT.disturbances()]);
            }
            if (lower != step) {
                x[axis] = -lower;
                negative = mapping.apply(x, mapping.fractions, new double[LAYOUT.disturbances()]);
            }
            for (int row = 0; row < half.length; row++) {
                residual[row] = Math.max(residual[row], Math.max(Math.abs(positive[row] - a[row][axis] * upper),
                    Math.abs(negative[row] + a[row][axis] * lower)));
            }
            int[] range = mapping.stateLevels(axis, half[axis]);
            if (range != null) {
                // The finite alphabet also makes interior transmission kinks cheap to check exactly per tap.
                for (int level = range[1]; level <= range[2]; level++) {
                    double offset = level / (double) (ControlCurve.LEVELS - 1)
                        - mapping.fractions[range[0]];
                    x[axis] = offset;
                    double[] actual = mapping.apply(x, mapping.fractions, new double[LAYOUT.disturbances()]);
                    for (int row = 0; row < half.length; row++) {
                        residual[row] = Math.max(residual[row], Math.abs(actual[row] - a[row][axis] * offset));
                    }
                }
            }
        }

        private void input(int axis) {
            double[] u = mapping.fractions();
            double upper = roundedUpper == null ? Math.min(control[axis], 1 - u[axis]) : roundedUpper[axis];
            double lower = roundedLower == null ? Math.min(control[axis], u[axis]) : roundedLower[axis];
            if (roundedLower == null && (!(upper > 0) || !(lower > 0))) {
                throw new IllegalArgumentException("Trim must leave authority on both sides");
            }
            double resolution = Math.ulp((float) mapping.fractions[axis]);
            if (!(upper >= 0) || !(lower >= 0) || Math.max(upper, lower) < resolution) {
                throw new IllegalArgumentException("No resolvable applied input span");
            }
            u[axis] += upper;
            double[] positive = mapping.apply(new double[half.length], u, new double[LAYOUT.disturbances()]);
            u[axis] = mapping.fractions[axis] - lower;
            double[] negative = mapping.apply(new double[half.length], u, new double[LAYOUT.disturbances()]);
            double lowerNorm = 0;
            double upperNorm = 0;
            for (int row = 0; row < half.length; row++) {
                // A reachable level may coincide with the nominal fraction. Use the resolved side's secant,
                // and still include the exact near-zero endpoint mismatch in the residual below.
                minus[row][axis] = lower >= resolution ? -negative[row] / lower : positive[row] / upper;
                plus[row][axis] = upper >= resolution ? positive[row] / upper : -negative[row] / lower;
                lowerNorm = Math.hypot(lowerNorm, minus[row][axis] / half[row]);
                upperNorm = Math.hypot(upperNorm, plus[row][axis] / half[row]);
            }
            for (int row = 0; row < half.length; row++) {
                b[row][axis] = lowerNorm < upperNorm ? minus[row][axis] : plus[row][axis];
            }
            inputResidual(positive, axis, upper);
            inputResidual(negative, axis, -lower);
            if (roundedMinimum != null) {
                for (int level = roundedMinimum[axis]; level <= roundedMaximum[axis]; level++) {
                    u[axis] = level / (double) (ControlCurve.LEVELS - 1);
                    double offset = u[axis] - mapping.fractions[axis];
                    double[] actual = mapping.apply(new double[half.length], u, new double[LAYOUT.disturbances()]);
                    inputResidual(actual, axis, offset);
                }
            }
        }

        private void inputResidual(double[] actual, int axis, double offset) {
            for (int row = 0; row < half.length; row++) {
                // The certificate retains both secant plants: its common residual box must enclose either one,
                // not just the nominal secant chosen for synthesis, especially at asymmetric rounded endpoints.
                residual[row] = Math.max(residual[row], Math.max(Math.abs(actual[row] - b[row][axis] * offset),
                    Math.max(Math.abs(actual[row] - minus[row][axis] * offset),
                        Math.abs(actual[row] - plus[row][axis] * offset))));
            }
        }

        private void wrench(int axis) {
            double[] w = new double[LAYOUT.disturbances()];
            w[axis] = disturbance[axis];
            double[] positive = mapping.apply(new double[half.length], mapping.fractions, w);
            w[axis] = -disturbance[axis];
            double[] negative = mapping.apply(new double[half.length], mapping.fractions, w);
            for (int row = 0; row < half.length; row++) {
                e[row][axis] = (positive[row] - negative[row]) / (2 * disturbance[axis]);
                residual[row] = Math.max(residual[row], Math.abs((positive[row] + negative[row]) / 2));
            }
        }

        private void joint(int sign) {
            double[] u = mapping.fractions();
            double[] delta = new double[u.length];
            for (int input = 0; input < u.length; input++) {
                double width = roundedLower == null ? control[input]
                    : sign > 0 ? roundedUpper[input] : roundedLower[input];
                double next = roundedMinimum == null ? Math.clamp(u[input] + sign * width, 0, 1)
                    : (sign > 0 ? roundedMaximum[input] : roundedMinimum[input])
                        / (double) (ControlCurve.LEVELS - 1);
                delta[input] = next - u[input];
                u[input] = next;
            }
            double[] actual = mapping.apply(new double[half.length], u, new double[LAYOUT.disturbances()]);
            double[] prediction = Linear.multiply(b, delta);
            double[] lowerPrediction = Linear.multiply(minus, delta);
            double[] upperPrediction = Linear.multiply(plus, delta);
            for (int row = 0; row < half.length; row++) {
                cross[row] = Math.max(cross[row], Math.abs(actual[row] - prediction[row]));
                residual[row] = Math.max(residual[row], Math.max(cross[row],
                    Math.max(Math.abs(actual[row] - lowerPrediction[row]),
                        Math.abs(actual[row] - upperPrediction[row]))));
            }
        }

        Result result() {
            if (column != half.length + control.length + LAYOUT.disturbances() + 2) {
                throw new IllegalStateException("Incomplete linearization");
            }
            return new Result(new Plant(a, b, e), minus, plus, residual, cross, half, control);
        }
    }

    static Vec3 logarithm(Quaterniond quaternion) {
        Quaterniond q = new Quaterniond(quaternion).normalize();
        if (q.w < 0) {
            q.mul(-1);
        }
        double norm = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        if (norm == 0) {
            return Vec3.ZERO;
        }
        double scale = 2 * Math.atan2(norm, q.w) / norm;
        return new Vec3(q.x * scale, q.y * scale, q.z * scale);
    }

    private static Vec3 vector(double[] values, int offset) {
        return new Vec3(values[offset], values[offset + 1], values[offset + 2]);
    }

    private static void put(double[] values, int offset, Vec3 vector) {
        values[offset] = vector.x;
        values[offset + 1] = vector.y;
        values[offset + 2] = vector.z;
    }

    private static Vec3 world(Vec3 local, double heading) {
        return Trajectory.right(heading).scale(local.x).add(0, local.y, 0)
            .add(Trajectory.forward(heading).scale(local.z));
    }

    private static Vec3 local(Vec3 world, double heading) {
        return new Vec3(world.dot(Trajectory.right(heading)), world.y,
            world.dot(Trajectory.forward(heading)));
    }
}
