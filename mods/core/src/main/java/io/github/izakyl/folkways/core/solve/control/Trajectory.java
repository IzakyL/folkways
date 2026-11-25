package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Smooth position and heading reference: a chain of closed-form primitives in time.
 *
 * <p>Every primitive moves one scalar through the septic smoothstep {@code w(u) = 35u^4 - 84u^5 + 70u^6 - 20u^7},
 * whose first three derivatives vanish at both ends: a speed along a fixed line ({@link Straight}), the velocity
 * heading at constant speed ({@link Turn}) or the heading of a hovering airframe ({@link Hold}). Primitives are
 * joined where velocity is constant and acceleration, jerk and snap are zero (rest or steady cruise), so position is
 * C4 and heading C3 across the whole mission: the attitude, which follows the translational demand, is C2 and the
 * angular acceleration is continuous. Snap is bounded by construction. Time-scaling a primitive (a longer ramp, a
 * slower turn, a lower cruise speed) does not disturb its neighbours, which keeps re-planning local.
 *
 * <p>The airframe's heading is the horizontal velocity direction whenever it moves horizontally (the zero-torque
 * trim demand has no sideslip axis); hovering and vertical primitives may turn the heading on their own profile.
 * Headings are angles about world up, {@code forward(psi) = (-sin psi, 0, -cos psi)}; the heading frame's right
 * axis is {@code forward x up}.
 */
final class Trajectory {
    /** max |w'|, max |w''|, max |w'''| over [0, 1]. */
    static final double PEAK_RATE = 35.0 / 16;
    static final double PEAK_ACCELERATION = peak(2);
    static final double PEAK_JERK = peak(3);
    private static final Vec3 UP = new Vec3(0, 1, 0);

    /** World kinematics at one instant; heading derivatives about world up. */
    record Kinematics(double time, Vec3 position, Vec3 velocity, Vec3 acceleration, Vec3 jerk, Vec3 snap,
                      double heading, double headingRate, double headingAcceleration) {
        Vec3 forward() {
            return Trajectory.forward(heading);
        }

        Vec3 right() {
            return Trajectory.right(heading);
        }

        Kinematics at(double value) {
            return new Kinematics(value, position, velocity, acceleration, jerk, snap, heading, headingRate,
                headingAcceleration);
        }

        /**
         * Trim demand in the heading frame and its first two time derivatives: rows are value, rate and
         * acceleration; columns are horizontal speed along the heading, vertical speed, lateral, longitudinal and
         * vertical acceleration (the trim solve's five demand axes).
         */
        double[][] demand() {
            Vec3 f = forward();
            Vec3 r = right();
            double w = headingRate;
            double dw = headingAcceleration;
            // d f/dt = -w r, d r/dt = w f; second derivatives by the product rule.
            Vec3 df = r.scale(-w);
            Vec3 dr = f.scale(w);
            Vec3 ddf = r.scale(-dw).subtract(f.scale(w * w));
            Vec3 ddr = f.scale(dw).subtract(r.scale(w * w));
            Vec3 v = velocity;
            Vec3 a = acceleration;
            Vec3 j = jerk;
            Vec3 s = snap;
            return new double[][] {
                {v.dot(f), v.y, a.dot(r), a.dot(f), a.y},
                {a.dot(f) + v.dot(df), a.y, j.dot(r) + a.dot(dr), j.dot(f) + a.dot(df), j.y},
                {j.dot(f) + 2 * a.dot(df) + v.dot(ddf), j.y, s.dot(r) + 2 * j.dot(dr) + a.dot(ddr),
                    s.dot(f) + 2 * j.dot(df) + a.dot(ddf), s.y}};
        }

        /** Horizontal velocity across the heading; the trim demand assumes none. */
        double sideslip() {
            return velocity.dot(right());
        }
    }

    /** One primitive on local time [0, duration]. */
    sealed interface Segment permits Straight, Turn, Hold, Vertical, Braking {
        double duration();

        Kinematics at(double time);

        /** The translational demand and heading rate are constant over the whole primitive. */
        boolean steady();

        default Kinematics first() {
            return at(0);
        }

        default Kinematics end() {
            return at(duration());
        }
    }

    /**
     * Motion along a fixed unit direction from one speed to another, with the heading turned on the same
     * profile. A horizontal straight keeps its heading along the direction of travel.
     */
    record Straight(Vec3 start, Vec3 direction, double fromSpeed, double toSpeed, double duration,
                    double fromHeading, double toHeading) implements Segment {
        Straight {
            validate(duration);
            if (!Double.isFinite(fromSpeed) || !Double.isFinite(toSpeed) || Math.abs(direction.length() - 1) > 1.0e-9) {
                throw new IllegalArgumentException("Invalid straight primitive");
            }
        }

        @Override
        public Kinematics at(double time) {
            double t = Math.clamp(time, 0, duration);
            double u = t / duration;
            double change = toSpeed - fromSpeed;
            double distance = fromSpeed * t + change * duration * integral(u);
            double speed = fromSpeed + change * step(u, 0);
            double acceleration = change * step(u, 1) / duration;
            double jerk = change * step(u, 2) / (duration * duration);
            double snap = change * step(u, 3) / (duration * duration * duration);
            double turn = toHeading - fromHeading;
            return new Kinematics(t, start.add(direction.scale(distance)), direction.scale(speed),
                direction.scale(acceleration), direction.scale(jerk), direction.scale(snap),
                fromHeading + turn * step(u, 0), turn * step(u, 1) / duration,
                turn * step(u, 2) / (duration * duration));
        }

        @Override
        public boolean steady() {
            return fromSpeed == toSpeed && fromHeading == toHeading;
        }

        double length() {
            return (fromSpeed + toSpeed) / 2 * duration;
        }
    }

    /**
     * Level turn at constant speed: the velocity heading follows the smoothstep from one heading to the other.
     * The plan view is symmetric about the corner bisector, so its displacement is equal along both legs.
     */
    record Turn(Vec3 start, double speed, double fromHeading, double toHeading, double duration) implements Segment {
        private static final int PANELS = 24;

        Turn {
            validate(duration);
            if (!Double.isFinite(speed) || speed < 0 || !Double.isFinite(fromHeading) || !Double.isFinite(toHeading)) {
                throw new IllegalArgumentException("Invalid turn primitive");
            }
        }

        @Override
        public Kinematics at(double time) {
            double t = Math.clamp(time, 0, duration);
            double u = t / duration;
            double turn = toHeading - fromHeading;
            double heading = fromHeading + turn * step(u, 0);
            double w = turn * step(u, 1) / duration;
            double dw = turn * step(u, 2) / (duration * duration);
            double ddw = turn * step(u, 3) / (duration * duration * duration);
            Vec3 f = forward(heading);
            Vec3 r = right(heading);
            // v = V f; f' = -w r, r' = w f.
            Vec3 velocity = f.scale(speed);
            Vec3 acceleration = r.scale(-speed * w);
            Vec3 jerk = r.scale(-speed * dw).subtract(f.scale(speed * w * w));
            Vec3 snap = r.scale(-speed * ddw).add(r.scale(speed * w * w * w))
                .subtract(f.scale(3 * speed * w * dw));
            return new Kinematics(t, start.add(displacement(t)), velocity, acceleration, jerk, snap, heading, w, dw);
        }

        @Override
        public boolean steady() {
            return false;
        }

        /** Plan-view displacement after {@code time}: Gauss-Legendre on fixed panels of the smooth integrand. */
        Vec3 displacement(double time) {
            double t = Math.clamp(time, 0, duration);
            double width = duration / PANELS;
            double x = 0;
            double z = 0;
            for (int panel = 0; panel * width < t; panel++) {
                double from = panel * width;
                double to = Math.min(t, from + width);
                double half = (to - from) / 2;
                double middle = (to + from) / 2;
                for (int node = 0; node < NODES.length; node++) {
                    double heading = fromHeading + (toHeading - fromHeading) * step((middle + half * NODES[node])
                        / duration, 0);
                    x += WEIGHTS[node] * half * -Math.sin(heading);
                    z += WEIGHTS[node] * half * -Math.cos(heading);
                }
            }
            return new Vec3(x * speed, 0, z * speed);
        }
    }

    /** Constant forward speed with a smooth vertical-speed ramp, including a steady climb or descent. */
    record Vertical(Vec3 start, double speed, double fromVertical, double toVertical, double duration,
                    double heading, double fromSpeed) implements Segment {
        Vertical(Vec3 start, double speed, double fromVertical, double toVertical, double duration, double heading) {
            this(start, speed, fromVertical, toVertical, duration, heading, speed);
        }

        Vertical {
            validate(duration);
        }

        @Override
        public Kinematics at(double time) {
            double t = Math.clamp(time, 0, duration);
            double u = t / duration;
            double change = toVertical - fromVertical;
            Vec3 forward = Trajectory.forward(heading);
            double height = fromVertical * t + change * duration * integral(u);
            double horizontalChange = speed - fromSpeed;
            double distance = fromSpeed * t + horizontalChange * duration * integral(u);
            Vec3 delta = forward.scale(horizontalChange).add(0, change, 0);
            return new Kinematics(t, start.add(forward.scale(distance)).add(0, height, 0),
                forward.scale(fromSpeed + horizontalChange * step(u, 0))
                    .add(0, fromVertical + change * step(u, 0), 0),
                delta.scale(step(u, 1) / duration), delta.scale(step(u, 2) / (duration * duration)),
                delta.scale(step(u, 3) / (duration * duration * duration)), heading, 0, 0);
        }

        @Override
        public boolean steady() {
            return fromVertical == toVertical && fromSpeed == speed;
        }
    }

    /** Viscous braking tail, ending below the parking speed rather than asking friction to stop in finite time. */
    record Braking(Vec3 start, double speed, double rate, double stop, double heading) implements Segment {
        Braking {
            if (!(speed > stop && stop > 0 && rate > 0)) {
                throw new IllegalArgumentException("Invalid braking tail");
            }
        }

        @Override
        public double duration() {
            return Math.log(speed / stop) / rate;
        }

        @Override
        public Kinematics at(double time) {
            double t = Math.clamp(time, 0, duration());
            double velocity = speed * Math.exp(-rate * t);
            Vec3 forward = Trajectory.forward(heading);
            return new Kinematics(t, start.add(forward.scale((speed - velocity) / rate)), forward.scale(velocity),
                forward.scale(-rate * velocity), forward.scale(rate * rate * velocity),
                forward.scale(-rate * rate * rate * velocity), heading, 0, 0);
        }

        @Override
        public boolean steady() {
            return false;
        }
    }

    /** Hover at one point while the heading follows the smoothstep (a pure wait when the headings agree). */
    record Hold(Vec3 position, double fromHeading, double toHeading, double duration) implements Segment {
        Hold {
            validate(duration);
        }

        @Override
        public Kinematics at(double time) {
            double t = Math.clamp(time, 0, duration);
            double u = t / duration;
            double turn = toHeading - fromHeading;
            return new Kinematics(t, position, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
                fromHeading + turn * step(u, 0), turn * step(u, 1) / duration,
                turn * step(u, 2) / (duration * duration));
        }

        @Override
        public boolean steady() {
            return fromHeading == toHeading;
        }
    }

    // Eight-point Gauss-Legendre nodes and weights on [-1, 1].
    private static final double[] NODES = {-0.9602898564975363, -0.7966664774136267, -0.5255324099163290,
        -0.1834346424956498, 0.1834346424956498, 0.5255324099163290, 0.7966664774136267, 0.9602898564975363};
    private static final double[] WEIGHTS = {0.1012285362903763, 0.2223810344533745, 0.3137066458778873,
        0.3626837833783620, 0.3626837833783620, 0.3137066458778873, 0.2223810344533745, 0.1012285362903763};

    private final List<Segment> segments;
    private final double[] starts;
    private final double duration;

    Trajectory(List<Segment> segments) {
        if (segments.isEmpty()) {
            throw new IllegalArgumentException("Empty trajectory");
        }
        this.segments = List.copyOf(segments);
        starts = new double[segments.size()];
        double time = 0;
        for (int index = 0; index < segments.size(); index++) {
            starts[index] = time;
            time += segments.get(index).duration();
        }
        duration = time;
    }

    List<Segment> segments() {
        return segments;
    }

    double duration() {
        return duration;
    }

    double start(int segment) {
        return starts[segment];
    }

    /** Index of the segment containing {@code time} (the later one at a junction). */
    int segment(double time) {
        int low = 0;
        int high = starts.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (starts[middle] <= time) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    /** Kinematics at mission time; before the start and after the end the aircraft holds its end state at rest. */
    Kinematics at(double time) {
        if (time <= 0) {
            return rest(segments.getFirst().first(), time);
        }
        if (time >= duration) {
            return rest(segments.getLast().end(), time);
        }
        int index = segment(time);
        return segments.get(index).at(time - starts[index]).at(time);
    }

    private static Kinematics rest(Kinematics end, double time) {
        return new Kinematics(time, end.position(), end.velocity(), Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, end.heading(),
            0, 0);
    }

    static Vec3 forward(double heading) {
        return new Vec3(-Math.sin(heading), 0, -Math.cos(heading));
    }

    static Vec3 right(double heading) {
        return forward(heading).cross(UP);
    }

    /** Heading of an airframe: its model forward axis, rotated by {@code orientation}, in plan view. */
    static double heading(CraftModel model, org.joml.Quaterniond orientation) {
        return heading(CraftModel.vector(orientation.transform(CraftModel.joml(model.forward()))));
    }

    /** Heading angle of a horizontal direction. */
    static double heading(Vec3 direction) {
        return Math.atan2(-direction.x, -direction.z);
    }

    /** Septic smoothstep and its derivatives with respect to u. */
    static double step(double u, int order) {
        return switch (order) {
            case 0 -> u * u * u * u * (35 - 84 * u + 70 * u * u - 20 * u * u * u);
            case 1 -> 140 * u * u * u * (1 - u) * (1 - u) * (1 - u);
            case 2 -> 420 * u * u * (1 - u) * (1 - u) * (1 - 2 * u);
            case 3 -> 840 * u * (1 - u) * (1 - 5 * u + 5 * u * u);
            default -> throw new IllegalArgumentException("order");
        };
    }

    /** Integral of the smoothstep from 0 to u; one half at u = 1. */
    static double integral(double u) {
        double u5 = u * u * u * u * u;
        return u5 * (7 - 14 * u + 10 * u * u - 2.5 * u * u * u);
    }

    private static double peak(int order) {
        double best = 0;
        for (int index = 0; index <= 20000; index++) {
            best = Math.max(best, Math.abs(step(index / 20000.0, order)));
        }
        return best;
    }

    private static void validate(double duration) {
        if (!Double.isFinite(duration) || duration <= 0) {
            throw new IllegalArgumentException("Primitive duration must be positive");
        }
    }

    @Override
    public String toString() {
        List<String> parts = new ArrayList<>();
        for (var segment : segments) {
            parts.add(segment.getClass().getSimpleName() + String.format("(%.2fs)", segment.duration()));
        }
        return "trajectory[duration=" + String.format("%.2f", duration) + "," + String.join(",", parts) + "]";
    }
}
