package io.github.izakyl.folkways.core.solve.control;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.world.phys.Vec3;

/**
 * Survey-time trim references consumed by live sessions.
 *
 * {@code ceiling} is the highest mass-centre height (world y) at which the operating trim still holds the route reserve
 * in the thinner air ({@link Reserve#ROUTE}); 0 when unknown (no ceiling enforced).
 */
record FlightPlan(double cruiseSpeed, double climbRate, Vec3 attitudeFrequencies, TrimMap trimMap,
                  FlightLimits limits, double ceiling, Corridor corridor, GainSchedule gains) {
    FlightPlan(double cruiseSpeed, double climbRate, Vec3 attitudeFrequencies, TrimMap trimMap,
               FlightLimits limits, double ceiling, GainSchedule gains) {
        this(cruiseSpeed, climbRate, attitudeFrequencies, trimMap, limits, ceiling, null, gains);
    }

    /**
     * The witnessed speed corridor along the heading of a craft that cannot hover (a runway-only fixed wing): the
     * tracker keeps its feedback between {@code minimum} and {@code maximum}. Null for hover-capable craft.
     */
    record Corridor(double minimum, double maximum) {
        Corridor {
            if (!Double.isFinite(minimum) || !Double.isFinite(maximum) || minimum < 0 || maximum < minimum) {
                throw new IllegalArgumentException("Invalid speed corridor");
            }
        }
    }

    boolean runwayOnly() {
        return corridor != null;
    }

    FlightPlan(double cruiseSpeed, double climbRate, Vec3 attitudeFrequencies, TrimMap trimMap,
               FlightLimits limits, GainSchedule gains) {
        this(cruiseSpeed, climbRate, attitudeFrequencies, trimMap, limits, 0, gains);
    }

    /** The service ceiling, or positive infinity when none was measured. */
    double serviceCeiling() {
        return ceiling > 0 ? ceiling : Double.POSITIVE_INFINITY;
    }

    /** Integral gain of every PID loop of the tracker, per cube of its frequency: poles -w/3 (double), -4w/3. */
    static final double INTEGRAL = 4.0 / 27;
    /** Phase margin the translational loops keep over everything below them. */
    private static final double PHASE_MARGIN = Math.PI / 4;
    private static final Map<Cascade.Key, Cascade> CASCADES = new ConcurrentHashMap<>();

    FlightPlan {
        if (gains == null || trimMap == null || trimMap.points().isEmpty() || limits == null
                || !Double.isFinite(cruiseSpeed) || cruiseSpeed < 0
                || !Double.isFinite(climbRate) || climbRate <= 0
                || !Double.isFinite(attitudeFrequencies.lengthSqr()) || attitudeFrequencies.x <= 0
                || attitudeFrequencies.y <= 0 || attitudeFrequencies.z <= 0 || !Double.isFinite(ceiling)) {
            throw new IllegalArgumentException("Incomplete reserved flight plan");
        }
    }

    /**
     * Outer frequency of the horizontal position loop. A horizontal correction is a tilt, so this loop closes
     * around the closed attitude loop of the slowest tilt axis (pitch or roll: the body axes across the airframe's
     * up axis) with the feedback's dead time ({@link FlightLimits#feedbackSeconds}); it is the
     * largest frequency for which that cascade keeps {@link #PHASE_MARGIN}.
     */
    double lateralFrequency() {
        return cascade().horizontal();
    }

    /** Outer frequency of the vertical position loop: thrust acts directly, through the actuator dead time only. */
    double verticalFrequency() {
        return cascade().vertical();
    }

    private Cascade cascade() {
        double tilt = Math.min(attitudeFrequencies.x, attitudeFrequencies.z);
        return CASCADES.computeIfAbsent(new Cascade.Key(tilt, limits.feedbackSeconds()),
            Cascade::of);
    }

    /**
     * Linear analysis of the tracker's position loops. Every loop is the tracker's PID on a double integrator,
     * {@code C(s) = w^2 + 2 w s + k w^3 / s} with {@code k = }{@link #INTEGRAL}. The tracker feeds the correction
     * tilt's rate forward, so the attitude loop acts on the whole error and closes from the commanded tilt as
     * {@code T(s) = d P(s) / (s^2 + d P(s))}, {@code P(s) = 2 w_a s + w_a^2 + k w_a^3 / s}, with the dead time
     * {@code d = exp(-s tau)}. (Damping only the measured rate would leave the attitude loop's slow poles near
     * {@code w_a / 3} in {@code T} and push the horizontal loop down to an eighth of {@code w_a}.) The horizontal
     * open loop is {@code C(s) T(s) / s^2} (acceleration is gravity times tilt and the
     * trim gradient that maps one into the other cancels gravity), the vertical one {@code C(s) d / s^2}.
     *
     * <p>Both outer frequencies are the largest that keep {@link #PHASE_MARGIN} at the first gain crossover; for
     * this PID shape the horizontal one is a little under half the attitude frequency.
     */
    private record Cascade(double horizontal, double vertical) {
        record Key(double attitude, double delay) {
        }

        static Cascade of(Key key) {
            double attitude = key.attitude();
            double delay = key.delay();
            double horizontal = largest(attitude, w -> margin(w, attitude, delay, true));
            double vertical = largest(4 / delay, w -> margin(w, attitude, delay, false));
            return new Cascade(horizontal, vertical);
        }

        /** Largest frequency in (0, ceiling] keeping the phase margin (which falls as the frequency rises). */
        private static double largest(double ceiling, DoubleUnaryOperator margin) {
            if (margin.applyAsDouble(ceiling) >= PHASE_MARGIN) {
                return ceiling;
            }
            double low = 0;
            double high = ceiling;
            for (int iteration = 0; iteration < 40; iteration++) {
                double middle = (low + high) / 2;
                if (margin.applyAsDouble(middle) >= PHASE_MARGIN) {
                    low = middle;
                } else {
                    high = middle;
                }
            }
            if (!(low > 0)) {
                throw new IllegalArgumentException("No stable translational loop");
            }
            return low;
        }

        /**
         * Phase margin at the open loop's first gain crossover, the phase unwrapped from low frequency where the
         * integral over the double integrator gives -270 degrees.
         */
        private static double margin(double w, double attitude, double delay, boolean horizontal) {
            double omega = 1.0e-4 * w;
            double[] value = loop(omega, w, attitude, delay, horizontal);
            double previous = Math.atan2(value[1], value[0]);
            double phase = previous;
            while (phase > -Math.PI) {
                phase -= 2 * Math.PI;
            }
            for (int step = 0; step < 100000; step++) {
                omega *= 1.002;
                value = loop(omega, w, attitude, delay, horizontal);
                double current = Math.atan2(value[1], value[0]);
                double change = current - previous;
                phase += change - 2 * Math.PI * Math.rint(change / (2 * Math.PI));
                previous = current;
                if (Math.hypot(value[0], value[1]) < 1) {
                    return Math.PI + phase;
                }
            }
            return Double.NEGATIVE_INFINITY;
        }

        /** Open loop at {@code s = j omega}, as {re, im}. */
        private static double[] loop(double omega, double w, double attitude, double delay, boolean horizontal) {
            double[] s = {0, omega};
            double[] controller = add(add(new double[] {w * w, 0}, scale(s, 2 * w)),
                divide(new double[] {INTEGRAL * w * w * w, 0}, s));
            double[] dead = {Math.cos(omega * delay), -Math.sin(omega * delay)};
            double[] inner = dead;
            if (horizontal) {
                double a = attitude;
                double[] stiffness = add(new double[] {a * a, 0}, divide(new double[] {INTEGRAL * a * a * a, 0}, s));
                double[] feedback = add(scale(s, 2 * a), stiffness);
                inner = divide(multiply(dead, feedback), add(multiply(s, s), multiply(dead, feedback)));
            }
            return divide(multiply(controller, inner), multiply(s, s));
        }

        private static double[] add(double[] a, double[] b) {
            return new double[] {a[0] + b[0], a[1] + b[1]};
        }

        private static double[] scale(double[] a, double factor) {
            return new double[] {a[0] * factor, a[1] * factor};
        }

        private static double[] multiply(double[] a, double[] b) {
            return new double[] {a[0] * b[0] - a[1] * b[1], a[0] * b[1] + a[1] * b[0]};
        }

        private static double[] divide(double[] a, double[] b) {
            double norm = b[0] * b[0] + b[1] * b[1];
            return new double[] {(a[0] * b[0] + a[1] * b[1]) / norm, (a[1] * b[0] - a[0] * b[1]) / norm};
        }
    }
}
