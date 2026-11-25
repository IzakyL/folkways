package io.github.izakyl.folkways.core.solve.control;

import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;

/**
 * Feasibility-checked reference for one mission, sampled per tick by the controller.
 *
 * <p>Kinematics come from the closed-form {@link Trajectory}. The trim attitude is known at the planner's
 * knots exactly (value, implicit-function rate, and the rate's derivative along the route) and is interpolated
 * between them by quintic Hermite splines, so attitude is C2 in time and the angular acceleration is continuous.
 * Feed-forward fractions (trim plus the least-norm correction carrying the rotational torque) are interpolated
 * by cubic Hermite splines. Nothing is forward-simulated.
 *
 * <p>Frames: position, velocity, acceleration and force are world; angular velocity, angular acceleration and
 * torque are body axes, like {@link CraftModel}. The heading frame is the airframe yawed so its
 * {@link CraftModel#forward()} points along the trajectory heading.
 */
final class Reference {
    /**
     * One planner knot; {@code values} etc. are pitch and roll relative to the heading. {@code fractions} and
     * {@code fractionRates} are the knot's feed-forward and its (difference) rate, as checked by the planner. For
     * sampling between knots the feed-forward is split into the zero-torque trim ({@code trim}, with its exact
     * rate {@code trimRates}), the torque-carrying part ({@code torqueMap}: least-norm fraction change per
     * normalized body torque on the knot's hull) and the remaining {@code base} (the hull at the actual rates):
     * the torque part is then evaluated with the exact torque of the sampled instant instead of interpolated
     * between knots, where it changes fastest (pitching into and out of an acceleration). {@code kink} marks a
     * knot on a propeller inflow kink, whose rates are the interpolant's rather than the trim's (none exists).
     */
    record Knot(double time, double[] values, double[] rates, double[] accelerations, double[] fractions,
                double[] fractionRates, double[] trim, double[] trimRates, double[] base, double[][] torqueMap,
                boolean kink) {
        Knot(double time, double[] values, double[] rates, double[] accelerations, double[] fractions,
             double[] fractionRates) {
            this(time, values, rates, accelerations, fractions, fractionRates, null, null, null, null, false);
        }
    }

    /**
     * Everything the controller needs at one instant. {@code fractions} is the steady wrench feed-forward;
     * {@code commands} leads it by each actuator's spool response, so a first-order actuator driven by the
     * command reaches the feed-forward fraction on time. {@code pitch} and {@code roll} are the trim attitude
     * relative to the heading frame ({@link Trim#orientation(Vec3, double, double)}).
     */
    record Point(double time, Vec3 position, Vec3 velocity, Vec3 acceleration, Vec3 jerk, double heading,
                 double headingRate, Quaterniond attitude, Vec3 angularVelocity, Vec3 angularAcceleration,
                 Vec3 force, Vec3 torque, double[] fractions, double[] commands, double pitch, double roll) {
    }

    /** Required dynamics at one instant, from kinematics and the trim attitude's pitch and roll derivatives. */
    record Dynamics(Quaterniond trim, Quaterniond attitude, Vec3 headingVelocity, Vec3 headingForce, Vec3 force,
                    Vec3 angularVelocity, Vec3 angularAcceleration, Vec3 torque) {
        /** State in the heading frame, for the actuator hull. */
        CraftModel.State state(Vec3 position) {
            return new CraftModel.State(position, trim, headingVelocity, angularVelocity);
        }
    }

    private final CraftModel model;
    private final CraftModel.Environment environment;
    private final Trajectory trajectory;
    private final Knot[] knots;
    private final double[] leads;

    Reference(CraftModel model, CraftModel.Environment environment, Trajectory trajectory,
                      List<Knot> knots, double[] leads) {
        if (knots.isEmpty()) {
            throw new IllegalArgumentException("Reference without knots");
        }
        this.model = model;
        this.environment = environment;
        this.trajectory = trajectory;
        this.knots = knots.toArray(Knot[]::new);
        this.leads = leads.clone();
        for (int index = 1; index < this.knots.length; index++) {
            if (!(this.knots[index].time() > this.knots[index - 1].time())) {
                throw new IllegalArgumentException("Knots must increase in time");
            }
        }
    }

    Trajectory trajectory() {
        return trajectory;
    }

    double duration() {
        return trajectory.duration();
    }

    List<Knot> knots() {
        return List.of(knots);
    }

    /** Spool lead of each control, in seconds: a per-tick first-order chase by r needs 0.05/r. */
    double[] leads() {
        return leads.clone();
    }

    Point sample(double time) {
        Point current = point(time);
        double[] later = point(time + Linearization.TICK).fractions();
        for (int control = 0; control < later.length; control++) {
            // Invert f_next = f + r * (command - f) on the actual tick interval. A derivative approximation
            // differentiates the piecewise torque/map/base again and jumps at knots even when f is continuous.
            current.commands()[control] = current.fractions()[control] + leads[control]
                * (later[control] - current.fractions()[control]) / Linearization.TICK;
        }
        return current;
    }

    /** The continuous fraction path, without differentiating it for the spool command. */
    private Point point(double time) {
        var kinematics = trajectory.at(time);
        double t = Math.clamp(time, knots[0].time(), knots[knots.length - 1].time());
        int index = interval(t);
        Knot a = knots[index];
        Knot b = knots[Math.min(index + 1, knots.length - 1)];
        double h = b.time() - a.time();
        double s = h <= 0 ? 0 : (t - a.time()) / h;
        double[][] angles = angles(a, b, h, s);
        var dynamics = dynamics(model, environment, kinematics, angles[0][0], angles[1][0], angles[0][1],
            angles[1][1], angles[0][2], angles[1][2]);
        int controls = a.fractions().length;
        double[] fractions = new double[controls];
        double[] commands = new double[controls];
        if (a.torqueMap() == null || b.torqueMap() == null) {
            for (int control = 0; control < controls; control++) {
                double[] value = h <= 0 ? new double[] {a.fractions()[control], a.fractionRates()[control]}
                    : cubic(s, h, a.fractions()[control], a.fractionRates()[control], b.fractions()[control],
                        b.fractionRates()[control]);
                fractions[control] = value[0];
                commands[control] = value[0];
            }
        } else {
            Vec3 torque = normalized(dynamics.torque());
            for (int control = 0; control < controls; control++) {
                double[] trim = h <= 0 ? new double[] {a.trim()[control], a.trimRates()[control]}
                    : cubic(s, h, a.trim()[control], a.trimRates()[control], b.trim()[control],
                        b.trimRates()[control]);
                double base = a.base()[control] + s * (b.base()[control] - a.base()[control]);
                double[] map = new double[3];
                for (int axis = 0; axis < 3; axis++) {
                    map[axis] = a.torqueMap()[control][axis] + s * (b.torqueMap()[control][axis]
                        - a.torqueMap()[control][axis]);
                }
                double carried = map[0] * torque.x + map[1] * torque.y + map[2] * torque.z;
                fractions[control] = trim[0] + base + carried;
                commands[control] = fractions[control];
            }
        }
        return new Point(time, kinematics.position(), kinematics.velocity(), kinematics.acceleration(),
            kinematics.jerk(), kinematics.heading(), kinematics.headingRate(), dynamics.attitude(),
            dynamics.angularVelocity(), dynamics.angularAcceleration(), dynamics.force(), dynamics.torque(),
            fractions, commands, angles[0][0], angles[1][0]);
    }

    /** Pitch and roll (value, rate, acceleration) between two knots. */
    private static double[][] angles(Knot a, Knot b, double h, double s) {
        double[] angle;
        double[] roll;
        if (h <= 0) {
            angle = new double[] {a.values()[0], a.rates()[0], a.accelerations()[0]};
            roll = new double[] {a.values()[1], a.rates()[1], a.accelerations()[1]};
        } else {
            angle = quintic(s, h, a.values()[0], a.rates()[0], a.accelerations()[0], b.values()[0], b.rates()[0],
                b.accelerations()[0]);
            roll = quintic(s, h, a.values()[1], a.rates()[1], a.accelerations()[1], b.values()[1], b.rates()[1],
                b.accelerations()[1]);
        }
        return new double[][] {angle, roll};
    }

    private Vec3 normalized(Vec3 torque) {
        double weight = model.mass() * environment.gravity().apply(trajectory.at(0).position()).length();
        return torque.scale(1 / (weight * Math.max(1, model.size().length() / 2)));
    }

    /** Normalized body torque ({@code / (weight * half diagonal)}) a planner knot requires. */
    static Vec3 normalizedTorque(CraftModel model, CraftModel.Environment environment, double time,
                                 Trajectory trajectory, double[] channels, double[] rates, double[] accelerations) {
        var kinematics = trajectory.at(time);
        var dynamics = dynamics(model, environment, kinematics, channels[0], channels[1], rates[0], rates[1],
            accelerations[0], accelerations[1]);
        double weight = model.mass() * environment.gravity().apply(kinematics.position()).length();
        return dynamics.torque().scale(1 / (weight * Math.max(1, model.size().length() / 2)));
    }

    private int interval(double time) {
        int low = 0;
        int high = knots.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (knots[middle].time() <= time) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return Math.min(low, Math.max(0, knots.length - 2));
    }

    /**
     * World attitude, body rates and the required wrench for kinematics and trim pitch/roll derivatives.
     *
     * <p>The world attitude is {@code Y(heading) * Q(pitch, roll)}, where Q is the trim attitude relative to the
     * model's own forward and Y the yaw about up. Body angular velocity is the trim's own plus the heading rate
     * seen in body axes; differentiating the body components of the fixed up axis adds {@code -w_trim x up_body}.
     * Force balances the translational demand like the trim solve: {@code m (a - g + drag v)}. Torque balances
     * Euler's equations with the integrator's reciprocal angular damping: {@code I (alpha + drag w) + w x I w}.
     */
    static Dynamics dynamics(CraftModel model, CraftModel.Environment environment,
                             Trajectory.Kinematics kinematics, double pitch, double roll, double pitchRate,
                             double rollRate, double pitchAcceleration, double rollAcceleration) {
        Vec3 forward = model.forward();
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        double yaw = kinematics.heading() - Trajectory.heading(forward);
        var trim = Trim.orientation(forward, pitch, roll);
        var heading = new Quaterniond().rotationY(yaw);
        var attitude = new Quaterniond(heading).mul(trim);
        Vec3[] rates = TrimGrid.bodyRates(forward, roll, pitchRate, rollRate, pitchAcceleration,
            rollAcceleration);
        Vec3 up = CraftModel.vector(trim.transformInverse(new org.joml.Vector3d(0, 1, 0)));
        double w = kinematics.headingRate();
        Vec3 omega = rates[0].add(up.scale(w));
        Vec3 alpha = rates[1].add(up.scale(kinematics.headingAcceleration())).subtract(rates[0].cross(up).scale(w));
        double[] demand = kinematics.demand()[0];
        double mass = model.mass();
        double drag = environment.approximateDrag();
        Vec3 velocity = forward.scale(demand[0]).add(0, demand[1], 0);
        Vec3 acceleration = right.scale(demand[2]).add(forward.scale(demand[3])).add(0, demand[4], 0);
        Vec3 gravity = environment.gravity().apply(kinematics.position());
        Vec3 headingForce = acceleration.subtract(gravity).add(velocity.scale(drag)).scale(mass);
        Vec3 force = CraftModel.vector(heading.transform(CraftModel.joml(headingForce)));
        Matrix3d inertia = model.inertia();
        Vec3 momentum = CraftModel.vector(inertia.transform(CraftModel.joml(omega)));
        Vec3 torque = CraftModel.vector(inertia.transform(CraftModel.joml(alpha.add(omega.scale(drag)))))
            .add(omega.cross(momentum));
        return new Dynamics(trim, attitude, velocity, headingForce, force, omega, alpha, torque);
    }

    /** Quintic Hermite on [0, 1] scaled by h: value, first and second derivative with respect to time. */
    static double[] quintic(double s, double h, double p0, double v0, double a0, double p1, double v1, double a1) {
        double s2 = s * s;
        double s3 = s2 * s;
        double s4 = s3 * s;
        double s5 = s4 * s;
        double[] h0 = {1 - 10 * s3 + 15 * s4 - 6 * s5, -30 * s2 + 60 * s3 - 30 * s4, -60 * s + 180 * s2 - 120 * s3};
        double[] h1 = {s - 6 * s3 + 8 * s4 - 3 * s5, 1 - 18 * s2 + 32 * s3 - 15 * s4, -36 * s + 96 * s2 - 60 * s3};
        double[] h2 = {0.5 * s2 - 1.5 * s3 + 1.5 * s4 - 0.5 * s5, s - 4.5 * s2 + 6 * s3 - 2.5 * s4,
            1 - 9 * s + 18 * s2 - 10 * s3};
        double[] h3 = {0.5 * s3 - s4 + 0.5 * s5, 1.5 * s2 - 4 * s3 + 2.5 * s4, 3 * s - 12 * s2 + 10 * s3};
        double[] h4 = {-4 * s3 + 7 * s4 - 3 * s5, -12 * s2 + 28 * s3 - 15 * s4, -24 * s + 84 * s2 - 60 * s3};
        double[] h5 = {10 * s3 - 15 * s4 + 6 * s5, 30 * s2 - 60 * s3 + 30 * s4, 60 * s - 180 * s2 + 120 * s3};
        double[] result = new double[3];
        for (int order = 0; order < 3; order++) {
            double scale = Math.pow(h, -order);
            result[order] = scale * (h0[order] * p0 + h * h1[order] * v0 + h * h * h2[order] * a0
                + h * h * h3[order] * a1 + h * h4[order] * v1 + h5[order] * p1);
        }
        return result;
    }

    /** Cubic Hermite: value and first derivative with respect to time. */
    static double[] cubic(double s, double h, double p0, double v0, double p1, double v1) {
        double s2 = s * s;
        double s3 = s2 * s;
        double value = (2 * s3 - 3 * s2 + 1) * p0 + (s3 - 2 * s2 + s) * h * v0 + (-2 * s3 + 3 * s2) * p1
            + (s3 - s2) * h * v1;
        double rate = ((6 * s2 - 6 * s) * p0 + (3 * s2 - 4 * s + 1) * h * v0 + (-6 * s2 + 6 * s) * p1
            + (3 * s2 - 2 * s) * h * v1) / h;
        return new double[] {value, rate};
    }

    @Override
    public String toString() {
        return "reference[" + trajectory + ",knots=" + knots.length + ",leads=" + Arrays.toString(leads) + "]";
    }
}
