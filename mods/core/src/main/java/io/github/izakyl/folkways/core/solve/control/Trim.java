package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * One steady model, one normalized five-axis reserve box, shared by every flight mode.
 *
 * <p>The model at one state (attitude, velocity, angular velocity): the {@link #baseline()} wrench with every
 * control at level 0, plus each control's own wrench change as a smooth curve of its command fraction
 * ({@link ControlCurve}), from the exact wrench at each of its 16 input levels. Controls add: each part is
 * driven by one control, so the wrench of a command is the baseline plus every control's curve at its fraction.
 */
final class Trim {
    // Numerical accuracy, not admission headroom. Forces and moments use weight and weight * half diagonal.
    static final double ACCURACY = 1.0e-5;
    private static final int ITERATIONS = 320;

    record Fit(double residual, double[] fractions) {
        Fit {
            fractions = fractions.clone();
        }

        @Override
        public double[] fractions() {
            return fractions.clone();
        }
    }

    private final CraftModel model;
    private final CraftModel.State state;
    private final CraftModel.Environment environment;
    private final double weight;
    private final double length;
    private final double[] baseline;
    private final ControlCurve[] curves;

    private Trim(CraftModel model, CraftModel.State state, CraftModel.Environment environment) {
        this.model = model;
        this.state = state;
        this.environment = environment;
        weight = model.mass() * environment.gravity().apply(state.position()).length();
        length = Math.max(1, model.size().length() / 2);
        baseline = new double[6];
        curves = new ControlCurve[model.points().size()];
    }

    /**
     * Each call evaluates at most one part (a control's part at all 15 nonzero levels counts as one: it is a few
     * arithmetic operations each); large airframes cannot monopolize a calibration tick.
     */
    static final class Build {
        private final Trim hull;
        private final int[] input;
        private final double[][] passive;
        private double[][] samples;
        private final List<List<Integer>> affected = new ArrayList<>();
        private int part;
        private int point = -1;

        Build(CraftModel model, CraftModel.State state, CraftModel.Environment environment) {
            this(new Trim(model, state, environment));
        }

        private Build(Trim hull) {
            this.hull = hull;
            input = new int[hull.model.points().size()];
            passive = new double[hull.model.parts().size()][];
            for (int control = 0; control < input.length; control++) {
                affected.add(new ArrayList<>());
            }
        }

        boolean step() {
            if (point == input.length) {
                return true;
            }
            if (part == (point < 0 ? hull.model.parts().size() : affected.get(point).size())) {
                if (point >= 0) {
                    input[point] = 0;
                    hull.curves[point] = new ControlCurve(samples);
                }
                point++;
                part = 0;
                samples = new double[ControlCurve.LEVELS][6];
                return point == input.length;
            }
            int index = point < 0 ? part : affected.get(point).get(part);
            var component = hull.model.parts().get(index);
            if (point < 0) {
                record(component, index);
                double[] value = wrench(component);
                for (int axis = 0; axis < 6; axis++) {
                    hull.baseline[axis] += value[axis];
                }
                passive[index] = value;
            } else {
                for (int level = 1; level < ControlCurve.LEVELS; level++) {
                    input[point] = level;
                    double[] value = wrench(component);
                    for (int axis = 0; axis < 6; axis++) {
                        samples[level][axis] += value[axis] - passive[index][axis];
                    }
                }
                input[point] = 0;
            }
            part++;
            return false;
        }

        private double[] wrench(CraftModel.Part component) {
            return hull.normalized(component.wrench(hull.state, component.steadyTargets(input, hull.state),
                hull.environment, 0.05 / hull.environment.substeps()));
        }

        private void add(int control, int index) {
            if (control >= 0 && !affected.get(control).contains(index)) {
                affected.get(control).add(index);
            }
        }

        private void record(CraftModel.Part part, int index) {
            if (part instanceof CraftModel.Propeller propeller) {
                add(propeller.point(), index);
            } else if (part instanceof CraftModel.SmartPropeller smart) {
                add(smart.propeller().point(), index);
            } else if (part instanceof CraftModel.Flywheel wheel) {
                add(wheel.point(), index);
            } else if (part instanceof CraftModel.Balloon balloon) {
                for (var gas : balloon.gases()) {
                    for (int control : gas.points()) {
                        add(control, index);
                    }
                }
            }
        }

        Trim result() {
            if (point != input.length) {
                throw new IllegalStateException("Trim force hull is incomplete");
            }
            return hull;
        }
    }

    /** Normalized steady wrench with every control at zero: world force / weight, body moment / (weight * length). */
    double[] baseline() {
        return baseline.clone();
    }

    /**
     * Normalized wrench change of each control from level 0 to full, in the same frame as {@link #baseline()}: the
     * curve's chord. Its whole-range effect, for bookkeeping that needs no local slope (which controls act at all,
     * on which axis, how strongly); the model itself is {@link #curve}.
     */
    double[] column(int control) {
        return curves[control].chord();
    }

    /** The control's wrench change from level 0 as a smooth function of its fraction. */
    ControlCurve curve(int control) {
        return curves[control];
    }

    /** d(wrench)/d(fraction) of a control at a fraction: the local column of the linearized model there. */
    double[] slope(int control, double fraction) {
        return curves[control].slope(fraction);
    }

    int controls() {
        return curves.length;
    }

    /**
     * Whether each control drives a part with steady authority. A control that only drives flywheels has none: at
     * constant wheel speed there is no drive torque, and the gyroscopic torque of a spun-up wheel in a rotating
     * airframe is incidental, reached only through the wheel's slow spool. Trims and feed-forward corrections use
     * sustained controls only; the others stay at zero.
     */
    static boolean[] sustained(CraftModel model) {
        boolean[] result = new boolean[model.points().size()];
        for (var part : model.parts()) {
            int point = part instanceof CraftModel.Propeller propeller ? propeller.point()
                : part instanceof CraftModel.SmartPropeller smart ? smart.propeller().point() : -1;
            if (point >= 0) {
                result[point] = true;
            } else if (part instanceof CraftModel.Balloon balloon) {
                for (var gas : balloon.gases()) {
                    for (int control : gas.points()) {
                        result[control] = true;
                    }
                }
            }
        }
        return result;
    }

    double weight() {
        return weight;
    }

    double length() {
        return length;
    }

    CraftModel.State state() {
        return state;
    }

    double[] error(Vec3 force, Vec3 torque, double[] fractions) {
        double[] result = normalized(new CraftModel.Wrench(state.local(force), torque));
        for (int axis = 0; axis < 6; axis++) {
            result[axis] = baseline[axis] - result[axis];
        }
        for (int point = 0; point < curves.length; point++) {
            double[] value = curves[point].value(fractions[point]);
            for (int axis = 0; axis < 6; axis++) {
                result[axis] += value[axis];
            }
        }
        return result;
    }

    private double[] normalized(CraftModel.Wrench wrench) {
        Vec3 force = state.world(wrench.force()).scale(1 / weight);
        Vec3 torque = wrench.torque().scale(1 / (weight * length));
        return new double[] {force.x, force.y, force.z, torque.x, torque.y, torque.z};
    }

    /**
     * Smallest correction authority over the five reserve axes, each divided by its share of the steady trim reserve
     * ({@link Reserve#trim}): at least the configured reserve exactly when the trim box is reachable on every
     * axis alone. A control contributes the larger of its model's changes toward either end of its range, along the
     * axis (the curves are monotone in level, so the ends bound what the whole range reaches).
     */
    double headroom(Fit fit) {
        double[] shares = Reserve.trim(1).axes(model.forward());
        Vec3 up = Envelope.up(environment, state.position());
        Vec3 forward = state.world(model.forward()).multiply(1, 0, 1).normalize();
        double[][] axes = {{up.x, up.y, up.z, 0, 0, 0}, {forward.x, forward.y, forward.z, 0, 0, 0},
            {0, 0, 0, 1, 0, 0}, {0, 0, 0, 0, 1, 0}, {0, 0, 0, 0, 0, 1}};
        double minimum = Double.POSITIVE_INFINITY;
        for (int index = 0; index < axes.length; index++) {
            var axis = axes[index];
            double positive = 0;
            double negative = 0;
            for (int point = 0; point < curves.length; point++) {
                var curve = curves[point];
                double here = dot(axis, curve.value(fit.fractions[point]));
                double toFull = dot(axis, curve.value(1)) - here;
                double toZero = -here;
                positive += Math.max(0, Math.max(toFull, toZero));
                negative += Math.max(0, Math.max(-toFull, -toZero));
            }
            minimum = Math.min(minimum, Math.min(positive, negative) / shares[index]);
        }
        return minimum;
    }

    Fit fit(Vec3 worldForce, Vec3 torque, double[] seed) {
        var search = search(worldForce, torque, seed);
        while (!search.step()) {
            // Acceptance checks request the complete fit; surveys advance one coordinate per work item.
        }
        return search.result();
    }

    FitSearch search(Vec3 worldForce, Vec3 torque, double[] seed) {
        return new FitSearch(worldForce, torque, seed);
    }

    /**
     * Bounded least squares by cyclic coordinate descent: each control in turn moves to the fraction in [0, 1] that
     * best delivers what the others leave ({@link ControlCurve#closest}: the distance along one curve is
     * unimodal, so its minimizer over the range is found exactly). Exact in one sweep per coordinate on straight
     * curves, as the projection onto a linear column was.
     */
    final class FitSearch {
        private final double[] fractions;
        private final double[] residual;
        private int point;
        private int iteration;
        private boolean initialized;
        private boolean done;
        private double movement;

        private FitSearch(Vec3 force, Vec3 torque, double[] seed) {
            fractions = seed == null ? new double[curves.length] : seed.clone();
            for (int control = 0; control < fractions.length; control++) {
                fractions[control] = Math.clamp(fractions[control], 0, 1);
            }
            residual = normalized(new CraftModel.Wrench(state.local(force), torque));
            for (int axis = 0; axis < 6; axis++) {
                residual[axis] -= baseline[axis];
            }
        }

        boolean step() {
            if (done) {
                return true;
            }
            if (curves.length == 0) {
                done = true;
                return true;
            }
            if (!initialized) {
                double[] value = curves[point].value(fractions[point]);
                for (int axis = 0; axis < 6; axis++) {
                    residual[axis] -= value[axis];
                }
                if (++point == curves.length) {
                    initialized = true;
                    point = 0;
                }
                return false;
            }
            var curve = curves[point];
            double[] current = curve.value(fractions[point]);
            double[] target = new double[6];
            for (int axis = 0; axis < 6; axis++) {
                target[axis] = residual[axis] + current[axis];
            }
            double next = curve.closest(target, fractions[point]);
            if (next != fractions[point]) {
                double[] value = curve.value(next);
                double change = 0;
                for (int axis = 0; axis < 6; axis++) {
                    double delta = value[axis] - current[axis];
                    residual[axis] -= delta;
                    change += delta * delta;
                }
                movement += Math.sqrt(change);
                fractions[point] = next;
            }
            if (++point == curves.length) {
                point = 0;
                double error = Arrays.stream(residual).map(value -> value * value).sum();
                done = ++iteration == ITERATIONS || error <= ACCURACY * ACCURACY
                    || movement <= ACCURACY * ACCURACY;
                movement = 0;
            }
            return done;
        }

        Fit result() {
            if (!done) {
                throw new IllegalStateException("Trim fit is incomplete");
            }
            return new Fit(Arrays.stream(residual).map(value -> value * value).sum(), fractions);
        }
    }

    /**
     * The trim admission's correction axes, in the airframe's own plane: its forward axis and the lift normal
     * orthogonal to it. At a fixed attitude a pitched and banked airframe cannot push along the level heading,
     * which leaves that plane; the plane is the one both rotors and wings act in. Returns {support, longitudinal}.
     */
    Vec3[] planeAxes() {
        Vec3 along = state.world(model.forward()).normalize();
        Vec3 lift = state.world(Envelope.up(environment, state.position()));
        Vec3 up = lift.subtract(along.scale(lift.dot(along))).normalize();
        return new Vec3[] {up, along};
    }

    /**
     * Cooperative simultaneous reserve: the required world force and body torque, widened by the normalized
     * reserve along a support axis and a longitudinal axis ({@code reserve * max(weight, |F . axis|)}) and on all
     * three body moments ({@code reserve * max(weight * half diagonal, |tau_i|)}), must be reachable by fractions in
     * [0, 1] at all 32 corners. One corner fit per step, seeded; stops at the first miss.
     */
    final class ReserveCheck {
        private final Vec3 worldForce;
        private final Vec3 torque;
        private final double[] reserve;
        private final double[] seed;
        private final double[][] seeds;
        private final Vec3 up;
        private final Vec3 forward;
        private int corner;
        private boolean admitted = true;
        private boolean done;

        /** The steady trim admission box ({@link Reserve#trim}) of the configured reserve. */
        ReserveCheck(Vec3 worldForce, Vec3 torque, double reserve, double[] seed, Vec3 up, Vec3 forward) {
            this(worldForce, torque, Reserve.trim(reserve), seed, up, forward);
        }

        ReserveCheck(Vec3 worldForce, Vec3 torque, Reserve reserve, double[] seed, Vec3 up, Vec3 forward) {
            this(worldForce, torque, reserve, seed, null, up, forward);
        }

        /**
         * With one seed per corner ({@code seeds[corner]}, in corner order: bit k of the index is the sign on reserve
         * axis k): a solve that already holds each corner's fractions makes every fit a single confirming sweep. The
         * seeds only start the fits; the residual decides.
         */
        ReserveCheck(Vec3 worldForce, Vec3 torque, Reserve reserve, double[][] seeds, Vec3 up, Vec3 forward) {
            this(worldForce, torque, reserve, null, seeds, up, forward);
        }

        private ReserveCheck(Vec3 worldForce, Vec3 torque, Reserve reserve, double[] seed, double[][] seeds,
                             Vec3 up, Vec3 forward) {
            this.worldForce = worldForce;
            this.torque = torque;
            this.reserve = reserve.axes(model.forward());
            this.seed = seed == null ? null : seed.clone();
            this.seeds = seeds;
            this.up = up;
            this.forward = forward;
        }

        boolean step() {
            if (done) {
                return true;
            }
            double longitudinal = Math.max(weight, Math.abs(worldForce.dot(forward)));
            double support = Math.max(weight, Math.abs(worldForce.dot(up)));
            double moment = weight * length;
            Vec3 force = worldForce.add(up.scale(sign(corner, 0) * support * reserve[0]))
                .add(forward.scale(sign(corner, 1) * longitudinal * reserve[1]));
            Vec3 demand = torque.add(sign(corner, 2) * Math.max(moment, Math.abs(torque.x)) * reserve[2],
                sign(corner, 3) * Math.max(moment, Math.abs(torque.y)) * reserve[3],
                sign(corner, 4) * Math.max(moment, Math.abs(torque.z)) * reserve[4]);
            if (fit(force, demand, seeds == null ? seed : seeds[corner]).residual() > ACCURACY * ACCURACY) {
                admitted = false;
                done = true;
            } else if (++corner == 32) {
                done = true;
            }
            return done;
        }

        boolean admitted() {
            if (!done) {
                throw new IllegalStateException("Reserve check is incomplete");
            }
            return admitted;
        }

        /** Corners admitted before the first miss (32 when admitted). */
        int corners() {
            return corner;
        }
    }

    private static double dot(double[] left, double[] right) {
        double result = 0;
        for (int index = 0; index < left.length; index++) {
            result += left[index] * right[index];
        }
        return result;
    }

    private static int sign(int corner, int axis) {
        return (corner & (1 << axis)) == 0 ? -1 : 1;
    }

    static Quaterniond orientation(CraftModel model, double pitch, double roll) {
        return orientation(model.forward(), pitch, roll);
    }

    /** Pitch about the heading's right axis, then roll about the pitched forward axis. */
    static Quaterniond orientation(Vec3 forward, double pitch, double roll) {
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        return new Quaterniond().rotationAxis(pitch, right.x, right.y, right.z)
            .rotateAxis(roll, forward.x, forward.y, forward.z);
    }
}
