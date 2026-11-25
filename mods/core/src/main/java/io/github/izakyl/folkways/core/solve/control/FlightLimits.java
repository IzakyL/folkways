package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import net.minecraft.world.phys.Vec3;

/**
 * Maneuver authority measured on the trim map's feasibility boundary around the cruise state.
 *
 * <p>Translational authority comes from changing the steady state (attitude and actuators together): the
 * largest acceleration on each axis for which a trim still withholds the given reserve (the route reserve,
 * {@link Reserve#ROUTE}, for hover aircraft), so every maneuver planned from these limits keeps it. Rotational
 * authority comes from the cruise force hull: the largest moment on each body axis while lift, thrust and
 * the other two moments hold their trim values, minus the reserve withheld for correction.
 */
record FlightLimits(double forwardAcceleration, double deceleration, double verticalAcceleration,
                            double lateralAcceleration, double descentRate, Vec3 moments,
                            Vec3 angularAcceleration, Vec3 frequencies, double responseSeconds,
                            double feedbackSeconds) {
    FlightLimits {
        if (!positive(forwardAcceleration) || !positive(deceleration) || !positive(verticalAcceleration)
                || !positive(lateralAcceleration)
                || !Double.isFinite(descentRate) || descentRate < 0
                || !positive(responseSeconds) || !positive(feedbackSeconds) || feedbackSeconds > responseSeconds
                || !positive(moments) || !positive(angularAcceleration)
                || !positive(frequencies)) {
            throw new IllegalArgumentException("Invalid aircraft maneuver authority");
        }
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private static boolean positive(Vec3 value) {
        return value != null && positive(value.x) && positive(value.y) && positive(value.z);
    }

    /** Translational acceleration available along every axis, for procedures that do not resolve axes. */
    double acceleration() {
        return Math.min(Math.min(forwardAcceleration, deceleration),
            Math.min(verticalAcceleration, lateralAcceleration));
    }

    static FlightLimits of(CraftModel model, Envelope.Settings settings, double forward,
                                   double deceleration, double vertical, double lateral, Vec3 moments) {
        var inertia = model.inertia();
        double[] acceleration = new double[3];
        double[] budget = {moments.x, moments.y, moments.z};
        for (int axis = 0; axis < 3; axis++) {
            Vec3 direction = axis == 0 ? new Vec3(1, 0, 0) : axis == 1 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1);
            Vec3 required = CraftModel.vector(inertia.transform(CraftModel.joml(direction)));
            double[] torque = {Math.abs(required.x), Math.abs(required.y), Math.abs(required.z)};
            // A unit angular acceleration about this axis needs I*e; every body moment it touches must fit.
            acceleration[axis] = Double.POSITIVE_INFINITY;
            for (int component = 0; component < 3; component++) {
                if (torque[component] > 1.0e-12) {
                    acceleration[axis] = Math.min(acceleration[axis], budget[component] / torque[component]);
                }
            }
        }
        double response = responseSeconds(model);
        double feedback = feedbackSeconds(model);
        // For L(s)=(wn²+2*wn*s)/s², crossover/wn=sqrt(2+sqrt(5)). Retain 45 degrees phase margin over the dead
        // time the feedback actually sees: the spool is led like the feed-forward (feedbackSeconds).
        double crossoverRatio = Math.sqrt(2 + Math.sqrt(5));
        double phaseBudget = Math.atan(2 * crossoverRatio) - Math.PI / 4;
        double delayFrequency = phaseBudget / (crossoverRatio * feedback);
        double angle = Math.toRadians(settings.bankDegrees());
        Vec3 frequency = new Vec3(Math.min(delayFrequency, Math.sqrt(acceleration[0] / angle)),
            Math.min(delayFrequency, Math.sqrt(acceleration[1] / angle)),
            Math.min(delayFrequency, Math.sqrt(acceleration[2] / angle)));
        return new FlightLimits(forward, deceleration, vertical, lateral, 0, moments,
            new Vec3(acceleration[0], acceleration[1], acceleration[2]), frequency, response, feedback);
    }

    static double responseSeconds(CraftModel model) {
        return feedbackSeconds(model) + spoolSeconds(model);
    }

    /**
     * Dead time of the tracker's feedback: the control points' forecast delay and the control cycle, without the
     * spool. Every control's allocated change, feed-forward and feedback alike, is commanded ahead of its spool
     * by the lead {@code 0.05 / r} ({@link Tracking#leadTimes}, the feedback's rate entering the required
     * wrench rate): a per-tick chase {@code a' = a + r (c - a)} driven by {@code c = u + (u - u_prev) / r}
     * delivers {@code A/U = (z (1 + r) - 1) / (z (z - 1 + r))}, which is {@code 1 + O(s^2 T^2)} at
     * {@code z = e^{sT}}: no first-order lag remains.
     */
    static double feedbackSeconds(CraftModel model) {
        double response = 0.05;
        for (var point : model.points()) {
            response = Math.max(response, Math.max(0, point.delayTicks() - 1) * 0.05);
        }
        return response + cycleTicks(model) * 0.05;
    }

    /** Slowest actuator time constant: the lag a command's change takes to be delivered without lead. */
    static double spoolSeconds(CraftModel model) {
        double spool = 0;
        for (var part : model.parts()) {
            double time = 0;
            if (part instanceof CraftModel.Propeller propeller && propeller.point() >= 0) {
                time = -0.05 / Math.log1p(-propeller.response());
            } else if (part instanceof CraftModel.SmartPropeller) {
                time = -0.05 / Math.log1p(-0.15);
            } else if (part instanceof CraftModel.Flywheel) {
                time = -0.05 / Math.log1p(-1 / 32.0);
            } else if (part instanceof CraftModel.Balloon balloon) {
                for (var gas : balloon.gases()) {
                    if (gas.points().length > 0) {
                        time = Math.max(time, Math.max(gas.filling(), gas.emptying()) * 0.05);
                    }
                }
            }
            spool = Math.max(spool, time);
        }
        return spool;
    }

    /**
     * Ticks a live control cycle takes: the tracking request is closed-form (reference sample, trim-grid
     * sensitivity, PD), so the cycle is the allocation and the actual-response check, counted at their bounds.
     */
    static int cycleTicks(CraftModel model) {
        long parts = model.parts().size();
        long allocationWork = Allocation.maximumWork(model) + parts;
        return (int) Math.max(1, Math.ceil((double) allocationWork / ControlCycle.WORK_PER_TICK));
    }

    FlightLimits descent(double rate) {
        return new FlightLimits(forwardAcceleration, deceleration, verticalAcceleration,
            lateralAcceleration, rate, moments, angularAcceleration, frequencies, responseSeconds, feedbackSeconds);
    }

    /**
     * Cooperative boundary survey around one cruise trim. One work item advances at most one trim-search
     * or coordinate-fit step, so live surveys stay within their calibration budget.
     */
    static final class Measurement {
        private static final int DOUBLINGS = 24;
        /** Attitude bound of a route maneuver's translational acceleration, degrees (half the default bank). */
        static final double MANEUVER_DEGREES = 15;
        /** Moment authority is resolved to this fraction of the reserve moment (it may be smaller than it). */
        private static final double RESOLUTION = 1.0 / 64;
        private final CraftModel model;
        private final Reserve reserve;
        private final TrimMap.Point cruise;
        private final Envelope.Settings settings;
        private final CraftModel.Environment environment;
        private final Vec3 origin;
        private final Consumer<TrimMap.Point> turn;
        private final ArrayDeque<Runnable> work = new ArrayDeque<>();
        private final double quantum;
        private final double[] lateral = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final double[] longitudinal = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final double[] vertical = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final double[] moment = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
            Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final TrimMap.Point hover;
        private Trim.Build build;
        private FlightLimits result;
        private String failure = "";

        /** {@code reserve} is kept on top of every measured maneuver ({@link Reserve#ROUTE} for hover). */
        Measurement(CraftModel model, TrimMap map, TrimMap.Point cruise,
                    Envelope.Settings settings, CraftModel.Environment environment, Vec3 origin,
                    Reserve reserve, Consumer<TrimMap.Point> turn) {
            this.reserve = reserve;
            this.model = model;
            this.cruise = cruise;
            this.settings = settings;
            this.environment = environment;
            this.origin = origin;
            this.turn = turn;
            hover = hover(model, map, cruise);
            double gravity = environment.gravity().apply(origin).length();
            quantum = model.mass() * gravity * Math.max(1, model.size().length() / 2) * map.reserve();
            // The attitude limit bounds every commanded maneuver: a coordinated turn at the bank limit
            // needs g*tan(bank). No procedure asks for more translational acceleration than that.
            // A route keeps its maneuvers gentle: within the cruise attitude, not the full bank limit.
            boolean route = reserve.equals(Reserve.ROUTE);
            double ceiling = gravity * Math.tan(Math.toRadians(route ? Math.min(settings.bankDegrees(),
                MANEUVER_DEGREES) : settings.bankDegrees()));
            // The boundary only needs to be known to within the correction margin the reserve withholds;
            // the feasible side of the bracket is always the one reported.
            double tolerance = gravity * map.reserve();
            var grid = map.grid();
            for (int sign = 0; sign < 2; sign++) {
                double direction = sign == 0 ? 1 : -1;
                int index = sign;
                if (grid != null || route) {
                    // The boundary of the demand grid's own trim selection and admission, refined between its
                    // nodes by warm-started solves; vertical acceleration is the same solve off the grid axes.
                    // Procedures accelerate from and decelerate to hover, so the boundary is taken at both ends of
                    // the speed range they span (drag helps a deceleration at speed, not near hover) and the
                    // smaller kept.
                    for (double speed : hover == cruise ? new double[] {cruise.speed()}
                            : new double[] {cruise.speed(), 0}) {
                        boolean record = speed == cruise.speed();
                        work.add(() -> boundary(value -> probe(grid, new TrimSolve.Demand(speed, 0,
                            direction * value, 0)), ceiling, tolerance, record, value -> lateral[index] =
                            Math.min(lateral[index], value)));
                        work.add(() -> boundary(value -> probe(grid, new TrimSolve.Demand(speed, 0, 0,
                            direction * value)), ceiling, tolerance, false, value -> longitudinal[index] =
                            Math.min(longitudinal[index], value)));
                        work.add(() -> boundary(value -> probe(grid, new TrimSolve.Demand(speed, 0, 0, 0,
                            direction * value)), ceiling, tolerance, false, value -> vertical[index] =
                            Math.min(vertical[index], value)));
                    }
                    continue;
                }
                work.add(() -> boundary(value -> new TrimMap.Search(model, environment, settings, origin,
                    cruise.speed(), 0, direction * value).admission(), ceiling, tolerance, true,
                    value -> lateral[index] = value));
                work.add(() -> boundary(value -> new TrimMap.Search(model, environment, settings, origin,
                    cruise.speed(), 0, 0, direction * value, 0).admission(), ceiling, tolerance, false,
                    value -> longitudinal[index] = value));
                work.add(() -> boundary(value -> new TrimMap.Search(model, environment, settings, origin,
                    cruise.speed(), 0, 0, 0, direction * value).admission(), ceiling, tolerance, false,
                    value -> vertical[index] = value));
            }
            work.add(() -> moments(cruise));
            if (hover != cruise) {
                work.add(() -> moments(hover));
            }
            work.add(this::finish);
        }

        /** The hover trim (zero demand) the procedures start and end at; the cruise trim when none is known. */
        private static TrimMap.Point hover(CraftModel model, TrimMap map,
                                                   TrimMap.Point cruise) {
            if (cruise.speed() == 0) {
                return cruise;
            }
            var grid = map.grid();
            if (grid != null) {
                var sample = grid.sample(0, 0, 0, 0);
                if (sample != null) {
                    return new TrimMap.Point(0, 0, 0, Trim.orientation(model, sample.pitch(),
                        sample.roll()), sample.fractions(), Math.max(sample.headroom(), Double.MIN_NORMAL));
                }
            }
            // Without a demand grid no hover trim is known to be admitted: the cruise trim alone.
            return cruise;
        }

        boolean step() {
            if (!work.isEmpty()) {
                work.removeFirst().run();
            }
            return work.isEmpty();
        }

        /**
         * Admission of one demand, warm-started from the grid; a damped Newton step from a poor grid guess can stall
         * where the trim exists, so a refused warm solve is retried cold before the demand counts as infeasible.
         */
        private TrimMap.Probe probe(TrimGrid grid, TrimSolve.Demand demand) {
            var sample = grid == null ? null : grid.sample(demand);
            var guess = sample == null ? null : new TrimSolve.Guess(sample.pitch(), sample.roll(),
                sample.fractions());
            var warm = new TrimSolve(model, environment, settings, origin, demand, guess).admission(reserve);
            if (guess == null) {
                return warm;
            }
            return new TrimMap.Probe() {
                private TrimMap.Probe current = warm;
                private boolean retried;

                @Override
                public boolean step() {
                    if (!current.step()) {
                        return false;
                    }
                    if (current.result() == null && !retried) {
                        retried = true;
                        current = new TrimSolve(model, environment, settings, origin, demand, null)
                            .admission(reserve);
                        return false;
                    }
                    return true;
                }

                @Override
                public TrimMap.Point result() {
                    return current.result();
                }
            };
        }

        String failure() {
            return failure;
        }

        FlightLimits result() {
            if (!work.isEmpty() || !failure.isEmpty()) {
                throw new IllegalStateException("Maneuver authority is incomplete");
            }
            return result;
        }

        /** Largest feasible magnitude in [0, ceiling], bisected from the ceiling down. */
        private void boundary(DoubleFunction<TrimMap.Probe> factory, double ceiling, double tolerance,
                              boolean record, DoubleConsumer complete) {
            class Bisection implements Runnable {
                private double low;
                private double high = Double.NaN;
                private double value = ceiling;
                private TrimMap.Probe search;

                @Override
                public void run() {
                    if (search == null) {
                        search = factory.apply(value);
                    }
                    if (!search.step()) {
                        work.addFirst(this);
                        return;
                    }
                    var point = search.result();
                    search = null;
                    if (point != null) {
                        low = value;
                        if (record) {
                            turn.accept(point);
                        }
                    } else {
                        high = value;
                    }
                    if (low >= ceiling || Double.isFinite(high) && high - low <= tolerance) {
                        complete.accept(low);
                        return;
                    }
                    value = (low + high) / 2;
                    work.addFirst(this);
                }
            }
            work.addFirst(new Bisection());
        }

        /**
         * Rotational authority at one steady trim, with the same joint check the planner applies to every knot: a
         * body moment is usable when the trim's force and that moment, widened by the simultaneous reserve on lift,
         * forward force and all three moments ({@link Trim.ReserveCheck} on the airframe's plane axes),
         * stays reachable at all 32 corners. Each axis alone is bounded first (both signs), so a weak axis cannot
         * cap the others; the control law then demands all three at once, so the box those bounds shape is shrunk
         * until its eight corners pass together. Measured at hover and at cruise; the smaller is kept.
         */
        private void moments(TrimMap.Point trim) {
            var state = new CraftModel.State(origin, trim.orientation(), model.forward().scale(trim.speed()),
                Vec3.ZERO);
            if (build == null) {
                build = new Trim.Build(model, state, environment);
            }
            if (!build.step()) {
                work.addFirst(() -> moments(trim));
                return;
            }
            var hull = build.result();
            build = null;
            // Steady flight at zero angular velocity: weight and drag, no gyroscopic or damping moment.
            Vec3 force = environment.gravity().apply(origin).scale(-model.mass())
                .add(state.velocity().scale(model.mass() * environment.approximateDrag()));
            Vec3[] axes = hull.planeAxes();
            double[] single = new double[6];
            boolean[] admitted = new boolean[1];
            work.addFirst(new Runnable() {
                private double low;
                private double high = 1;
                private double value = 1;
                private int corner;
                private Corner check;

                @Override
                public void run() {
                    Vec3 bound = new Vec3(Math.min(single[0], single[1]), Math.min(single[2], single[3]),
                        Math.min(single[4], single[5]));
                    if (bound.x <= 0 || bound.y <= 0 || bound.z <= 0) {
                        for (int slot = 0; slot < 6; slot++) {
                            moment[slot] = 0;
                        }
                        return;
                    }
                    if (check == null) {
                        Vec3 torque = new Vec3(((corner & 1) == 0 ? -1 : 1) * value * bound.x,
                            ((corner & 2) == 0 ? -1 : 1) * value * bound.y,
                            ((corner & 4) == 0 ? -1 : 1) * value * bound.z);
                        check = new Corner(hull, force, torque, trim.fractions(), axes, admitted[0]);
                    }
                    if (!check.step()) {
                        work.addFirst(this);
                        return;
                    }
                    boolean feasible = check.admitted();
                    check = null;
                    if (feasible && ++corner < 8) {
                        work.addFirst(this);
                        return;
                    }
                    corner = 0;
                    if (feasible) {
                        low = value;
                    } else {
                        high = value;
                    }
                    double largest = Math.max(bound.x, Math.max(bound.y, bound.z));
                    if (low >= 1 || (high - low) * largest <= RESOLUTION * quantum) {
                        for (int slot = 0; slot < 6; slot++) {
                            double axis = slot < 2 ? bound.x : slot < 4 ? bound.y : bound.z;
                            moment[slot] = Math.min(moment[slot], low * axis);
                        }
                        return;
                    }
                    value = (low + high) / 2;
                    work.addFirst(this);
                }
            });
            for (int index = 5; index >= 0; index--) {
                int axis = index / 2;
                double direction = index % 2 == 0 ? 1 : -1;
                int slot = index;
                work.addFirst(new Runnable() {
                    private double low;
                    private double high = Double.NaN;
                    private double value = quantum;
                    private int doublings;
                    private Corner check;

                    @Override
                    public void run() {
                        if (check == null) {
                            double signed = direction * value;
                            Vec3 torque = axis == 0 ? new Vec3(signed, 0, 0)
                                : axis == 1 ? new Vec3(0, signed, 0) : new Vec3(0, 0, signed);
                            check = new Corner(hull, force, torque, trim.fractions(), axes, admitted[0]);
                        }
                        if (!check.step()) {
                            work.addFirst(this);
                            return;
                        }
                        boolean feasible = check.admitted();
                        check = null;
                        if (feasible) {
                            low = value;
                        } else {
                            high = value;
                        }
                        if (Double.isFinite(high) ? high - low <= RESOLUTION * quantum : ++doublings >= DOUBLINGS) {
                            single[slot] = low;
                            return;
                        }
                        value = Double.isFinite(high) ? (low + high) / 2 : value * 2;
                        work.addFirst(this);
                    }
                });
            }
            var zero = hull.new ReserveCheck(force, Vec3.ZERO, reserve, trim.fractions(), axes[0], axes[1]);
            work.addFirst(new Runnable() {
                @Override
                public void run() {
                    if (!zero.step()) {
                        work.addFirst(this);
                        return;
                    }
                    admitted[0] = zero.admitted();
                }
            });
        }

        /**
         * One moment test. On a trim the simultaneous reserve admits, the planner's joint check. A trim it does not
         * admit (a hand-picked witness) has no reserve box to keep: the moment, widened by the reserve moment in its
         * own direction, must merely be reachable.
         */
        private final class Corner {
            private final Trim.ReserveCheck check;
            private final Trim.FitSearch search;

            Corner(Trim hull, Vec3 force, Vec3 torque, double[] seed, Vec3[] axes, boolean joint) {
                if (joint) {
                    check = hull.new ReserveCheck(force, torque, reserve, seed, axes[0], axes[1]);
                    search = null;
                } else {
                    check = null;
                    search = hull.search(force, new Vec3(widen(torque.x), widen(torque.y), widen(torque.z)), seed);
                }
            }

            private double widen(double value) {
                return value == 0 ? 0 : value + Math.signum(value) * quantum;
            }

            boolean step() {
                return check != null ? check.step() : search.step();
            }

            boolean admitted() {
                return check != null ? check.admitted()
                    : search.result().residual() <= Trim.ACCURACY * Trim.ACCURACY;
            }
        }

        private void finish() {
            double turnAcceleration = Math.min(lateral[0], lateral[1]);
            // The joint check withholds the reserve on top of the moment: what it admits is maneuver authority.
            Vec3 usable = new Vec3(Math.min(moment[0], moment[1]), Math.min(moment[2], moment[3]),
                Math.min(moment[4], moment[5]));
            if (turnAcceleration <= 0) {
                failure = "no_reserved_turn_authority";
            } else if (longitudinal[0] <= 0) {
                failure = "no_reserved_thrust_excess";
            } else if (longitudinal[1] <= 0) {
                failure = "no_reserved_deceleration";
            } else if (Math.min(vertical[0], vertical[1]) <= 0) {
                failure = "no_reserved_vertical_authority";
            } else if (usable.x <= 0 || usable.y <= 0 || usable.z <= 0) {
                failure = "no_reserved_attitude_authority";
            } else {
                result = of(model, settings, longitudinal[0], longitudinal[1], Math.min(vertical[0], vertical[1]),
                    turnAcceleration, usable);
                // The reserve is kept for exactly this: the feedback's bandwidth comes from the maneuver authority
                // and the reserve together.
                double moment = model.mass() * environment.gravity().apply(origin).length()
                    * Math.max(1, model.size().length() / 2);
                var feedback = of(model, settings, longitudinal[0], longitudinal[1],
                    Math.min(vertical[0], vertical[1]), turnAcceleration,
                    usable.add(reserve.body(model.forward()).scale(moment)));
                result = new FlightLimits(result.forwardAcceleration(), result.deceleration(),
                    result.verticalAcceleration(), result.lateralAcceleration(), result.descentRate(), result.moments(),
                    result.angularAcceleration(), feedback.frequencies(), result.responseSeconds(),
                    result.feedbackSeconds());
            }
        }

        String diagnostics() {
            return "lateral=" + java.util.Arrays.toString(lateral) + ",longitudinal="
                + java.util.Arrays.toString(longitudinal) + ",vertical=" + java.util.Arrays.toString(vertical)
                + ",moments=" + java.util.Arrays.toString(moment);
        }
    }
}
