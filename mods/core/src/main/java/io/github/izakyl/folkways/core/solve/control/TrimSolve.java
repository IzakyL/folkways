package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * Zero-torque trim at one translational demand, as a smooth function of that demand, chosen so that its reserve box
 * is really reachable.
 *
 * <p>The six normalized wrench equations of the force model must hold exactly: the parts supply
 * {@code m*(a - g) + m*drag*v} and no moment. The model is the baseline wrench plus each control's smooth curve of
 * its fraction through the exact wrench at its 16 input levels ({@link ControlCurve}), so a propeller's dead
 * zone in axial inflow, or a control driving parts with different dead zones, is part of the model rather than a
 * bound on it.
 *
 * <p><b>Reserve.</b> A trim is only useful if, at its attitude, every corner of its reserve box ({@link
 * Reserve}: support and longitudinal force along the airframe's plane axes, and the three body moments, each
 * offset either way) is reachable at once by fractions in [0, 1] on the real curves; each corner may use its own
 * fractions. That is exactly what admission tests ({@link Trim.ReserveCheck}), so the selection optimizes the
 * same criterion: the unknowns are pitch {@code a = (pitch, roll)}, the trim fractions {@code u} of every active
 * control, and one set of fractions {@code v_c} per distinct corner {@code c} (the axes with a zero reserve do not
 * double the corners). The corner equations are written relative to the trim,
 * <pre>
 *   r(a, u) = 0,      q_c(a, u, v_c) = R(a)^T [sum_i w_i(a; v_ci) - w_i(a; u_i)] - o_c(a) = 0,
 * </pre>
 * with {@code w_i} control i's wrench curve on the hull at attitude {@code a}, {@code R(a)^T} taking the force rows
 * to the body frame and {@code o_c} the corner's offset in body axes: support {@code +-sigma * reserve} along the
 * lift normal of the airframe's plane, likewise longitudinal along its forward axis, and {@code +-reserve} on each
 * body moment, all normalized. Where {@code r = 0} this is the admission's corner equation. Written relative to the
 * trim and in the body frame, a direction no control can push (the horizontal body force of a multirotor whose rotors
 * all point up) is an identically zero row of the corner equations, not a direction that turns with the attitude, so
 * the corners never over-determine the attitude. The admission's support scale {@code max(weight, |F . n|)} has a
 * kink; the corners use the smooth, never smaller {@code sigma = sqrt(smax(1, x^2))}, {@code x = F . n / weight},
 * {@code smax(p, q) = (p + q + sqrt((p - q)^2 + eps^2)) / 2}, {@code eps = }{@link #SUPPORT_SMOOTHING}: at most
 * 2.5% further out than the admission's corner, and only where {@code |F . n|} crosses the weight.
 *
 * <p>Redundant actuators and attitude are resolved by minimizing
 * <pre>
 *   sum_i t_i u_i  +  mu/2 (pitch^2 + roll^2)  -  tau sum_i [ln u_i + ln(1 - u_i)]
 *                                              -  tau_c sum_c sum_i [ln v_ci + ln(1 - v_ci)]
 * </pre>
 * <ul>
 * <li>{@code t_i u_i} is control i's thrust in weights ({@code t_i}: the magnitude of its full-range force on the
 *     hull at this attitude and airflow, the curve's chord). The net force is fixed by the demand, so this is the
 *     thrust that cancels: one-sided thrusters running against each other or against a tilted lift vector.</li>
 * <li>{@code mu/2 (pitch^2 + roll^2)}, {@code mu = 1}: the extra lift a tilt takes, {@code 1/cos - 1}, per weight.
 *     The thrust term alone is linear in the fractions; this keeps the attitude strictly convex so the trim does not
 *     switch steeply between actuator mixes as the demand changes.</li>
 * <li>Log barriers with weight {@code tau} (the configured reserve) on the trim fractions and
 *     {@code tau_c = }{@link #CORNER_WEIGHT}{@code  * tau / corners} on every corner's fractions: together the
 *     corners pull on the trim like one more set of fractions, so a hover is as level as its reserve allows instead of
 *     tilted to center every corner. The corner fractions carry no
 *     cost of their own: for a given attitude each corner sits at the analytic center of the fractions that reach
 *     it, and the barrier's value there measures how deep inside the actuator range that corner is. The attitude and
 *     the trim fractions trade thrust and tilt against that depth, so the trim keeps every real corner strictly
 *     inside [0, 1]: a thrust propeller idling in its inflow dead zone, whose corners would need it to push both
 *     ways, or lift propellers trimmed so high that the support corner saturates them, is not a minimizer. A trim
 *     exists exactly where the reserve box is reachable at some attitude.</li>
 * </ul>
 * A strictly interior, unique minimizer makes the trim a smooth function of the demand by the implicit-function
 * theorem: the KKT conditions contain the curves' slopes, which are C3, and the corner offsets, which are smooth, so
 * the trim is C3 and its derivative is exact linear algebra on the converged KKT system (every term above, the
 * corners included) instead of a finite difference of independent searches. Thrust magnitudes, curves and corner
 * offsets change with attitude and airflow only through the hull; their derivatives come from the same stencil hulls
 * as the wrench's.
 *
 * <p><b>Which reserve.</b> The trim is shaped by the box it will be held to: the configured steady trim box ({@link
 * Reserve#trim}) unless the caller names another ({@link #reserve}, or {@link #admission(Reserve)},
 * which shapes and admits with the same box).
 *
 * <p><b>Solve.</b> A damped Newton iteration on the KKT conditions, primal-dual, from any interior point (the
 * equations need not hold at the start). Given the attitude and trim fractions the corners are independent, so the
 * KKT matrix is block-arrowed: one block per corner, coupled only to the attitude and trim fractions. Each corner
 * block is eliminated (a small dense factorization) and the Schur complement in attitude, trim fractions and trim
 * multipliers is solved; the cost grows linearly with the corners. The same factorization gives the
 * implicit-function derivatives. A cold start begins at the box center (every fraction one half, level attitude),
 * where every curve has slope (dead zones are at the low end), and follows the central path: the barrier weights
 * start {@link #PATH_START} times larger, where the solution is near the analytic center of the reachable set, and
 * shrink geometrically to their final value, each stage warm-starting the next. A control in a flat stretch of its
 * curve has no influence on the equations and the barrier alone would move it, so starting there could strand
 * Newton; the central path never goes there unless the trim itself does. Each iterate needs six hulls (center, plus
 * and minus pitch, plus and minus roll, and a mixed corner) for exact first and second attitude derivatives; each
 * step of this object evaluates one model part, one Newton step, or one reserve corner.
 */
final class TrimSolve implements TrimMap.Probe {
    /**
     * Weight of the tilt term, per weight: holding a tilt {@code theta} takes {@code 1/cos(theta) - 1 ~ theta^2/2} of
     * the weight in extra lift.
     */
    static final double ATTITUDE_WEIGHT = 1;
    /**
     * Barrier weight of all reserve corners' fractions together, relative to the trim fractions' barrier: each corner
     * weighs this over the number of corners, so the corners pull on the trim as one more set of fractions would.
     */
    static final double CORNER_WEIGHT = 1;
    /** Smoothing of the support scale's maximum, in squared weights. */
    static final double SUPPORT_SMOOTHING = 0.1;

    /** Normalized (weight, weight * half diagonal) residual accepted as exact balance. */
    static final double TOLERANCE = 1.0e-10;
    static final double STATIONARITY = 1.0e-10;
    static final double ANGLE_STEP = 1.0e-4;
    static final double SPEED_STEP = 1.0e-4;
    /** No supported procedure flies beyond this attitude; the pitch/roll chart also degenerates near 90 degrees. */
    static final double ATTITUDE_BOUND = 1.3;
    /** A cold start's first barrier weights, as a multiple of the final ones; each stage divides by the rate. */
    private static final double PATH_START = 100;
    private static final double PATH_RATE = 10;
    /** KKT residual at which an intermediate central-path stage hands over to the next. */
    private static final double PATH_TOLERANCE = 1.0e-6;
    /** Multiplier regularization: keeps directions no control reaches (identically zero rows) solvable. */
    private static final double REGULARIZATION = 1.0e-12;
    private static final int TRIALS = 40;
    /** Relative rounding of the merit function (a sum of many logarithms), below which changes are noise. */
    private static final double ROUNDOFF = 1.0e-13;
    /** Bound multipliers stay within this factor of their central values (as in IPOPT). */
    private static final double DUAL_BOUND = 1.0e10;
    private static final double[][] STENCIL = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}};
    private static final double[][] VELOCITY_STENCIL = {{0, 0}, {1, 0}, {0, 1}};

    /**
     * Translational demand in the heading frame; vertical acceleration is optional and not a grid axis. The
     * heading rate (about world up) is optional too: a turning airframe's passive parts (hull drag off the mass
     * centre, propeller inflow) feel the rotation, and a force they produce across the actuators' span can only
     * be balanced by attitude, so the trim is solved at that rotation.
     */
    record Demand(double speed, double verticalSpeed, double lateralAcceleration, double longitudinalAcceleration,
                  double verticalAcceleration, double headingRate) {
        Demand(double speed, double verticalSpeed, double lateralAcceleration, double longitudinalAcceleration) {
            this(speed, verticalSpeed, lateralAcceleration, longitudinalAcceleration, 0);
        }

        Demand(double speed, double verticalSpeed, double lateralAcceleration, double longitudinalAcceleration,
               double verticalAcceleration) {
            this(speed, verticalSpeed, lateralAcceleration, longitudinalAcceleration, verticalAcceleration, 0);
        }

        Demand {
            if (!Double.isFinite(speed) || !Double.isFinite(verticalSpeed) || !Double.isFinite(lateralAcceleration)
                    || !Double.isFinite(longitudinalAcceleration) || !Double.isFinite(verticalAcceleration)
                    || !Double.isFinite(headingRate)) {
                throw new IllegalArgumentException("Invalid trim demand");
            }
        }

        double[] coordinates() {
            return new double[] {speed, verticalSpeed, lateralAcceleration, longitudinalAcceleration};
        }

        static Demand of(double[] coordinates) {
            return new Demand(coordinates[0], coordinates[1], coordinates[2], coordinates[3]);
        }
    }

    record Guess(double pitch, double roll, double[] fractions) {
        Guess {
            fractions = fractions.clone();
        }
    }

    /**
     * A converged trim. {@code jacobian[channel][axis]} is the derivative of channel (0 pitch, 1 roll, 2+i the
     * fraction of control i) with respect to demand axis (speed, vertical speed, lateral and longitudinal
     * acceleration); it is null when derivatives were not requested. {@code vertical[channel]} is the same
     * implicit-function derivative with respect to the optional vertical acceleration (not a grid axis), and
     * {@code heading[channel]} with respect to the heading rate; null unless requested ({@link #headingDerivative}).
     */
    record Solution(Demand demand, double pitch, double roll, double[] fractions, double headroom,
                    boolean admitted, double[][] jacobian, double[] vertical, double[] heading) {
        Solution {
            fractions = fractions.clone();
        }

        Solution(Demand demand, double pitch, double roll, double[] fractions, double headroom, boolean admitted,
                 double[][] jacobian, double[] vertical) {
            this(demand, pitch, roll, fractions, headroom, admitted, jacobian, vertical, null);
        }

        /**
         * Rate of every channel along a demand trajectory whose rate is {@code rate} = (speed, vertical speed,
         * lateral, longitudinal, vertical acceleration[, heading acceleration]); exact chain rule on the
         * implicit-function derivative.
         */
        double[] rates(double[] rate) {
            if (jacobian == null || vertical == null) {
                throw new IllegalStateException("Trim derivatives were not requested");
            }
            double[] result = new double[jacobian.length];
            for (int channel = 0; channel < result.length; channel++) {
                for (int axis = 0; axis < 4; axis++) {
                    result[channel] += jacobian[channel][axis] * rate[axis];
                }
                result[channel] += vertical[channel] * rate[4];
            }
            if (rate.length > 5 && rate[5] != 0) {
                if (heading == null) {
                    throw new IllegalStateException("Heading-rate derivatives were not requested");
                }
                for (int channel = 0; channel < result.length; channel++) {
                    result[channel] += heading[channel] * rate[5];
                }
            }
            return result;
        }

        Quaterniond orientation(Vec3 forward) {
            return Trim.orientation(forward, pitch, roll);
        }

        double[] values() {
            double[] result = new double[2 + fractions.length];
            result[0] = pitch;
            result[1] = roll;
            System.arraycopy(fractions, 0, result, 2, fractions.length);
            return result;
        }
    }

    private enum Phase { STENCIL, VELOCITY, ADMISSION, DONE }

    /**
     * Local columns of every block on one hull: {@code trim[i]} control i's slope at its trim fraction (world force
     * rows, the trim's own equations), {@code body[i]} the same slope with body force rows (the corners' reference
     * term), {@code corners[c][i]} the body-frame slope at corner c's fraction. Indexed by active control.
     */
    private record Slopes(double[][] trim, double[][] body, double[][][] corners) {
    }

    private final CraftModel model;
    private final CraftModel.Environment environment;
    private final Envelope.Settings settings;
    private final Vec3 origin;
    private final Demand demand;
    private final Vec3 forward;
    private final Vec3 right;
    private final double mass;
    private final double weight;
    private final double barrier;
    private final boolean cold;
    private boolean derivatives;
    private boolean headingDerivative;
    private boolean admission;
    private Reserve admissionReserve;
    /** The reserve box that shapes the trim. */
    private Reserve reserve;
    /** Reserve axes (support, longitudinal, body x, y, z) with a nonzero reserve: corner c's sign on the k-th is bit k. */
    private int[] cornerAxes;
    private double[] cornerReserve;
    private int cornerCount;
    /** Barrier weights as a multiple of the final ones: above 1 on a cold start's central path. */
    private double path = 1;
    private int[] active;
    private double pitch;
    private double roll;
    private double[] fractions;
    private double[] multipliers;
    private double[][] corners;
    private double[][] cornerMultipliers;
    private double basePitch;
    private double baseRoll;
    private double[] baseFractions;
    private double[] baseMultipliers;
    private double[][] baseCorners;
    private double[][] baseCornerMultipliers;
    /** Barrier objective and constraint violation (l1) at the last accepted iterate. */
    private double baseObjective;
    private double baseViolation;
    /** Penalty on the constraint violation in the line search's merit; never decreases. */
    private double penalty;
    /** Directional derivative of the merit along the current direction. */
    private double descent;
    /** Primal shift of the last inertia correction, the starting guess for the next. */
    private double shift;
    /** Newton direction: shared block (attitude, trim fractions, trim multipliers), then each corner block. */
    private double[] direction;
    private double[][] cornerDirections;
    /**
     * Bound multipliers of the primal-dual barrier: {@code lower[i] ~ tau / u_i}, {@code upper[i] ~ tau / (1 - u_i)},
     * for the trim (by active control) and each corner, with their base values and Newton steps.
     */
    private double[] lower;
    private double[] upper;
    private double[][] cornerLower;
    private double[][] cornerUpper;
    private double[] baseLower;
    private double[] baseUpper;
    private double[][] baseCornerLower;
    private double[][] baseCornerUpper;
    private double[][] dualSteps;
    private double dualAlpha;
    /** A pending second-order correction of the full step: shared primal block and each corner's fractions. */
    private double[] correction;
    private double[][] cornerCorrections;
    private double alpha;
    private int iterations;
    private int backtracks;
    private final Trim[] hulls = new Trim[STENCIL.length];
    private Trim[] shifted = new Trim[2 * VELOCITY_STENCIL.length];
    private int stencil;
    private Trim.Build build;
    private Phase phase = Phase.STENCIL;
    /** Factorization at the last iterate: each corner block, its coupling solved through it, the Schur complement. */
    private Lu[] cornerBlocks;
    private double[][][] coupled;
    private Lu schur;
    private Trim.ReserveCheck reserveCheck;
    private double[] fractionLower;
    private double[] fractionUpper;
    private double headroom;
    private boolean admitted;
    private Solution solution;
    private boolean failed;
    private long work;
    private double lastResidual;
    private double lastStationarity;
    private String failure;

    TrimSolve(CraftModel model, CraftModel.Environment environment,
                      Envelope.Settings settings, Vec3 origin, Demand demand, Guess guess) {
        this.model = model;
        this.environment = environment;
        this.settings = settings;
        this.origin = origin;
        this.demand = demand;
        forward = model.forward();
        right = forward.cross(new Vec3(0, 1, 0));
        mass = model.mass();
        weight = mass * environment.gravity().apply(origin).length();
        barrier = settings.reserve();
        reserve = Reserve.trim(settings.reserve());
        cold = guess == null;
        fractions = new double[model.points().size()];
        if (guess != null) {
            pitch = guess.pitch();
            roll = guess.roll();
            for (int control = 0; control < fractions.length; control++) {
                fractions[control] = Math.clamp(guess.fractions()[control], 0.02, 0.98);
            }
        }
    }

    /**
     * Also solve the implicit-function derivative of the trim with respect to the four demand axes and the
     * vertical acceleration.
     */
    TrimSolve derivatives() {
        derivatives = true;
        return this;
    }

    /** Also solve the derivative of the trim with respect to the heading rate (implies {@link #derivatives()}). */
    TrimSolve headingDerivative() {
        derivatives = true;
        headingDerivative = true;
        shifted = new Trim[3 * VELOCITY_STENCIL.length];
        return this;
    }

    /**
     * Shape the trim by {@code reserve} instead of the configured steady trim box: the trim keeps that box reachable,
     * and exists only where it is.
     */
    TrimSolve reserve(Reserve reserve) {
        this.reserve = reserve;
        return this;
    }

    /** Also test the configured simultaneous reserve box and the bank limit at the converged trim. */
    TrimSolve admission() {
        admission = true;
        return this;
    }

    /**
     * Shape the trim by {@code reserve} ({@link #reserve(Reserve)}) and also test it, with the bank limit, at
     * the converged trim.
     */
    TrimSolve admission(Reserve reserve) {
        admission = true;
        admissionReserve = reserve;
        this.reserve = reserve;
        return this;
    }

    /** Optimize inside the certified fraction bounds instead of the legacy wrench reserve corners. */
    TrimSolve fractionBounds(double[] lower, double[] upper) {
        if (lower.length != fractions.length || upper.length != fractions.length) {
            throw new IllegalArgumentException("Incorrect fraction bounds");
        }
        for (int control = 0; control < lower.length; control++) {
            if (!Double.isFinite(lower[control]) || !Double.isFinite(upper[control])
                    || lower[control] < 0 || upper[control] < 0 || lower[control] + upper[control] >= 1) {
                throw new IllegalArgumentException("Empty fraction interval");
            }
            // Start strictly inside the new interval; the existing warm-start boundary fraction is numerical.
            fractions[control] = Math.clamp(fractions[control],
                lower[control] + 0.02 * (1 - lower[control] - upper[control]),
                1 - upper[control] - 0.02 * (1 - lower[control] - upper[control]));
        }
        // Clipping a formerly feasible warm start can violate the balance equations severely. Follow the same
        // central path as a cold start instead of starting at the final, sharply curved barrier near a new bound.
        path = PATH_START;
        fractionLower = lower.clone();
        fractionUpper = upper.clone();
        reserve = new Reserve(0, 0, 0, 0, 0);
        admission = true;
        return this;
    }

    long work() {
        return work;
    }

    @Override
    public boolean step() {
        work++;
        switch (phase) {
            case STENCIL -> {
                if (build == null) {
                    build = new Trim.Build(model, state(pitch + STENCIL[stencil][0] * ANGLE_STEP,
                        roll + STENCIL[stencil][1] * ANGLE_STEP, velocity(), demand.headingRate()), environment);
                }
                if (!build.step()) {
                    return false;
                }
                hulls[stencil++] = build.result();
                build = null;
                if (stencil == hulls.length) {
                    stencil = 0;
                    evaluate();
                }
            }
            case VELOCITY -> {
                if (build == null) {
                    var offset = VELOCITY_STENCIL[stencil % VELOCITY_STENCIL.length];
                    int component = stencil / VELOCITY_STENCIL.length;
                    // Components: forward speed, vertical speed, heading rate.
                    Vec3 shift = component == 0 ? forward : component == 1 ? new Vec3(0, 1, 0) : Vec3.ZERO;
                    double turn = demand.headingRate() + (component == 2 ? SPEED_STEP : 0);
                    build = new Trim.Build(model, state(pitch + offset[0] * ANGLE_STEP,
                        roll + offset[1] * ANGLE_STEP, velocity().add(shift.scale(SPEED_STEP)), turn), environment);
                }
                if (!build.step()) {
                    return false;
                }
                shifted[stencil++] = build.result();
                build = null;
                if (stencil == shifted.length) {
                    jacobian();
                }
            }
            case ADMISSION -> admit();
            case DONE -> {
                return true;
            }
        }
        return phase == Phase.DONE;
    }

    private Vec3 velocity() {
        return forward.scale(demand.speed()).add(0, demand.verticalSpeed(), 0);
    }

    private Vec3 force(Vec3 velocity) {
        return environment.gravity().apply(origin).scale(-mass)
            .add(velocity.scale(mass * environment.approximateDrag()))
            .add(right.scale(mass * demand.lateralAcceleration()))
            .add(forward.scale(mass * demand.longitudinalAcceleration()))
            .add(0, mass * demand.verticalAcceleration(), 0);
    }

    /** The trim state; the heading rate turns the airframe about world up (body angular velocity). */
    private CraftModel.State state(double pitch, double roll, Vec3 velocity, double headingRate) {
        var orientation = Trim.orientation(forward, pitch, roll);
        Vec3 rotation = headingRate == 0 ? Vec3.ZERO
            : CraftModel.vector(orientation.transformInverse(new org.joml.Vector3d(0, headingRate, 0)));
        return new CraftModel.State(origin, orientation, velocity, rotation);
    }

    /**
     * First iterate: the active controls, the reserve corners and the starting point. A warm start keeps the guess
     * and predicts each corner's fractions from the trim's local slopes (least-norm, kept inside the range); a cold
     * start is the box center at level attitude, on the central path. False when there is nothing to trim with.
     */
    private boolean initialize(Trim center) {
        List<Integer> effective = new ArrayList<>();
        boolean[] sustained = Trim.sustained(model);
        for (int control = 0; control < center.controls(); control++) {
            if (sustained[control] && norm(center.column(control)) > 1.0e-9) {
                effective.add(control);
            }
        }
        active = effective.stream().mapToInt(Integer::intValue).toArray();
        if (active.length == 0) {
            return false;
        }
        double[] axes = reserve.axes(forward);
        int count = 0;
        for (double value : axes) {
            count += value > 0 ? 1 : 0;
        }
        cornerAxes = new int[count];
        cornerReserve = new double[count];
        count = 0;
        for (int axis = 0; axis < axes.length; axis++) {
            if (axes[axis] > 0) {
                cornerAxes[count] = axis;
                cornerReserve[count++] = axes[axis];
            }
        }
        cornerCount = cornerAxes.length == 0 ? 0 : 1 << cornerAxes.length;
        for (int control = 0; control < fractions.length; control++) {
            fractions[control] = !contains(active, control) ? 0 : cold
                ? (fractionLower == null ? 0.5 : (fractionLower[control] + 1 - fractionUpper[control]) / 2)
                : fractions[control];
        }
        if (cold) {
            pitch = 0;
            roll = 0;
            path = PATH_START;
        }
        corners = new double[cornerCount][active.length];
        double[][] slopes = new double[active.length][];
        for (int index = 0; index < active.length; index++) {
            slopes[index] = body(center, center.slope(active[index], fractions[active[index]]));
        }
        double[][] normal = new double[6][6];
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 6; column++) {
                for (double[] slope : slopes) {
                    normal[row][column] += slope[row] * slope[column];
                }
            }
            normal[row][row] += 1.0e-9;
        }
        double[][] offsets = new double[cornerCount][];
        Vec3 force = force(velocity());
        for (int corner = 0; corner < cornerCount; corner++) {
            offsets[corner] = offset(center, force, corner);
        }
        double[][] solved = cornerCount == 0 ? new double[0][] : solve(normal, offsets);
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int index = 0; index < active.length; index++) {
                double change = solved == null ? 0 : dot(slopes[index], solved[corner]);
                corners[corner][index] = Math.clamp(fractions[active[index]] + change, 0.02, 0.98);
            }
        }
        cornerMultipliers = new double[cornerCount][];
        duals();
        basePitch = pitch;
        baseRoll = roll;
        baseFractions = fractions.clone();
        baseCorners = copy(corners);
        return true;
    }

    /**
     * Everything one iterate needs from the six stencil hulls: each block's residual, attitude Jacobian and
     * curvature, the slopes and their attitude rates, the thrust magnitudes, the Lagrangian's gradient, and the
     * line search's barrier objective and constraint violation.
     */
    private final class Iterate {
        final double[][] residual;
        final double[][][] attitude;
        final double[][][] curvature;
        final Slopes slope;
        final Slopes[] slopeRates;
        final Slopes bend;
        final double[][] thrust;
        /** The corner multipliers summed: every corner's equation holds the trim's curves with a minus sign. */
        final double[] total = new double[6];
        final double[] gradient;
        final double[][] cornerGradients;
        /** Gradient of the barrier objective alone (no multiplier terms), shared primal block and corners. */
        final double[] objectiveGradient;
        final double[][] cornerObjectiveGradients;
        final double objective;
        final double violation;
        final double worstResidual;
        final double worstStationarity;
        final double tau;
        final double cornerTau;

        Iterate() {
            int n = active.length;
            int size = n + 2;
            int blocks = 1 + cornerCount;
            double h = ANGLE_STEP;
            Vec3 force = force(velocity());
            double[][][] residuals = new double[hulls.length][][];
            Slopes[] slopes = new Slopes[hulls.length];
            for (int index = 0; index < hulls.length; index++) {
                residuals[index] = residuals(hulls[index], force);
                slopes[index] = index == 5 ? null : slopes(hulls[index]);
            }
            residual = residuals[0];
            attitude = new double[blocks][6][2];
            curvature = new double[blocks][6][3];
            for (int block = 0; block < blocks; block++) {
                for (int axis = 0; axis < 6; axis++) {
                    double c = residuals[0][block][axis];
                    double pp = residuals[1][block][axis];
                    double pm = residuals[2][block][axis];
                    double rp = residuals[3][block][axis];
                    double rm = residuals[4][block][axis];
                    attitude[block][axis][0] = (pp - pm) / (2 * h);
                    attitude[block][axis][1] = (rp - rm) / (2 * h);
                    curvature[block][axis][0] = (pp - 2 * c + pm) / (h * h);
                    curvature[block][axis][1] = (rp - 2 * c + rm) / (h * h);
                    curvature[block][axis][2] = (residuals[5][block][axis] - pp - rp + c) / (h * h);
                }
            }
            slope = slopes[0];
            slopeRates = new Slopes[] {difference(slopes[1], slopes[2], 2 * h),
                difference(slopes[3], slopes[4], 2 * h)};
            bend = curvatures(hulls[0]);
            // Thrust: the magnitude of each control's full force, in weights, at this attitude and its derivatives.
            thrust = new double[n][6];
            for (int index = 0; index < n; index++) {
                double c = force(hulls[0].column(active[index]));
                double pp = force(hulls[1].column(active[index]));
                double pm = force(hulls[2].column(active[index]));
                double rp = force(hulls[3].column(active[index]));
                double rm = force(hulls[4].column(active[index]));
                double mixed = force(hulls[5].column(active[index]));
                thrust[index] = new double[] {c, (pp - pm) / (2 * h), (rp - rm) / (2 * h),
                    (pp - 2 * c + pm) / (h * h), (rp - 2 * c + rm) / (h * h), (mixed - pp - rp + c) / (h * h)};
            }
            tau = barrier * path;
            cornerTau = cornerCount == 0 ? 0 : tau * CORNER_WEIGHT / cornerCount;
            objectiveGradient = new double[size];
            objectiveGradient[0] = ATTITUDE_WEIGHT * pitch;
            objectiveGradient[1] = ATTITUDE_WEIGHT * roll;
            double value = ATTITUDE_WEIGHT * (pitch * pitch + roll * roll) / 2;
            for (int index = 0; index < n; index++) {
                double u = fractions[active[index]];
                objectiveGradient[0] += u * thrust[index][1];
                objectiveGradient[1] += u * thrust[index][2];
                objectiveGradient[2 + index] = thrust[index][0]
                    + (-tau / lowerRoom(active[index], u) + tau / upperRoom(active[index], u));
                value += thrust[index][0] * u - tau * (Math.log(lowerRoom(active[index], u))
                    + Math.log(upperRoom(active[index], u)));
            }
            cornerObjectiveGradients = new double[cornerCount][n];
            for (int corner = 0; corner < cornerCount; corner++) {
                for (int index = 0; index < n; index++) {
                    double v = corners[corner][index];
                    cornerObjectiveGradients[corner][index] = barrierSlope(v, cornerTau);
                    value += barrierValue(v, cornerTau);
                }
            }
            objective = value;
            if (multipliers == null) {
                initializeMultipliers(this);
            }
            for (double[] lambda : cornerMultipliers) {
                for (int axis = 0; axis < 6; axis++) {
                    total[axis] += lambda[axis];
                }
            }
            // Stationarity of the Lagrangian: shared block (attitude, trim fractions), then each corner block.
            gradient = objectiveGradient.clone();
            for (int index = 0; index < n; index++) {
                gradient[2 + index] += dot(slope.trim()[index], multipliers) - dot(slope.body()[index], total);
            }
            for (int block = 0; block < blocks; block++) {
                double[] lambda = block == 0 ? multipliers : cornerMultipliers[block - 1];
                for (int axis = 0; axis < 6; axis++) {
                    gradient[0] += attitude[block][axis][0] * lambda[axis];
                    gradient[1] += attitude[block][axis][1] * lambda[axis];
                }
            }
            cornerGradients = new double[cornerCount][n];
            for (int corner = 0; corner < cornerCount; corner++) {
                for (int index = 0; index < n; index++) {
                    cornerGradients[corner][index] = cornerObjectiveGradients[corner][index]
                        + dot(slope.corners()[corner][index], cornerMultipliers[corner]);
                }
            }
            double sum = 0;
            double worst = 0;
            for (double[] row : residual) {
                for (double entry : row) {
                    sum += Math.abs(entry);
                    worst = Math.max(worst, Math.abs(entry));
                }
            }
            violation = sum;
            worstResidual = worst;
            double stationarity = max(gradient);
            for (double[] row : cornerGradients) {
                stationarity = Math.max(stationarity, max(row));
            }
            worstStationarity = stationarity;
        }

        boolean finite() {
            return Double.isFinite(objective) && Double.isFinite(violation) && Double.isFinite(worstStationarity);
        }
    }

    /**
     * The KKT matrix at one iterate, assembled once and factored with a primal shift: the shared block (Lagrangian
     * Hessian in attitude and trim fractions, the trim's constraint Jacobian, the multiplier regularization), and per
     * corner its block {@code [[D, S^T], [S, -delta]]} (D diagonal: the corners are separable in their fractions) and
     * its coupling to attitude and trim fractions.
     */
    private final class Kkt {
        final double[][] shared;
        final double[][][] blocks;
        final double[][][] couplings;

        /**
         * {@code exact}: the primal barrier's curvature {@code tau / u^2 + tau / (1 - u)^2}, as the implicit-function
         * derivative needs; otherwise the primal-dual one {@code z_l / u + z_u / (1 - u)}, which equals it at the
         * solution but scales the Newton step near a bound far better while iterating.
         */
        Kkt(Iterate point, boolean exact) {
            int n = active.length;
            int size = n + 2;
            int local = n + 6;
            shared = new double[size + 6][size + 6];
            shared[0][0] = ATTITUDE_WEIGHT;
            shared[1][1] = ATTITUDE_WEIGHT;
            for (int block = 0; block < 1 + cornerCount; block++) {
                double[] lambda = block == 0 ? multipliers : cornerMultipliers[block - 1];
                for (int axis = 0; axis < 6; axis++) {
                    shared[0][0] += lambda[axis] * point.curvature[block][axis][0];
                    shared[1][1] += lambda[axis] * point.curvature[block][axis][1];
                    shared[0][1] += lambda[axis] * point.curvature[block][axis][2];
                }
            }
            for (int index = 0; index < n; index++) {
                double u = fractions[active[index]];
                shared[0][0] += u * point.thrust[index][3];
                shared[1][1] += u * point.thrust[index][4];
                shared[0][1] += u * point.thrust[index][5];
                // The constraints' own curvature in the fraction: a control curve bends at a dead zone.
                shared[2 + index][2 + index] = (exact ? point.tau / Math.pow(lowerRoom(active[index], u), 2)
                    + point.tau / Math.pow(upperRoom(active[index], u), 2)
                    : lower[index] / lowerRoom(active[index], u) + upper[index] / upperRoom(active[index], u))
                    + dot(point.bend.trim()[index], multipliers) - dot(point.bend.body()[index], point.total);
                for (int angle = 0; angle < 2; angle++) {
                    double value = point.thrust[index][1 + angle]
                        + dot(point.slopeRates[angle].trim()[index], multipliers)
                        - dot(point.slopeRates[angle].body()[index], point.total);
                    shared[angle][2 + index] = value;
                    shared[2 + index][angle] = value;
                }
                for (int axis = 0; axis < 6; axis++) {
                    shared[2 + index][size + axis] = point.slope.trim()[index][axis];
                    shared[size + axis][2 + index] = point.slope.trim()[index][axis];
                }
            }
            shared[1][0] = shared[0][1];
            for (int axis = 0; axis < 6; axis++) {
                for (int angle = 0; angle < 2; angle++) {
                    shared[angle][size + axis] = point.attitude[0][axis][angle];
                    shared[size + axis][angle] = point.attitude[0][axis][angle];
                }
                shared[size + axis][size + axis] = -REGULARIZATION;
            }
            blocks = new double[cornerCount][local][local];
            couplings = new double[cornerCount][local][size];
            for (int corner = 0; corner < cornerCount; corner++) {
                double[] lambda = cornerMultipliers[corner];
                double[][] block = blocks[corner];
                double[][] coupling = couplings[corner];
                for (int index = 0; index < n; index++) {
                    double v = corners[corner][index];
                    block[index][index] = (exact ? barrierCurvature(v, point.cornerTau)
                        : cornerLower[corner][index] / v + cornerUpper[corner][index] / (1 - v))
                        + dot(point.bend.corners()[corner][index], lambda);
                    for (int axis = 0; axis < 6; axis++) {
                        block[index][n + axis] = point.slope.corners()[corner][index][axis];
                        block[n + axis][index] = point.slope.corners()[corner][index][axis];
                        coupling[n + axis][2 + index] = -point.slope.body()[index][axis];
                    }
                    coupling[index][0] = dot(point.slopeRates[0].corners()[corner][index], lambda);
                    coupling[index][1] = dot(point.slopeRates[1].corners()[corner][index], lambda);
                }
                for (int axis = 0; axis < 6; axis++) {
                    block[n + axis][n + axis] = -REGULARIZATION;
                    coupling[n + axis][0] = point.attitude[1 + corner][axis][0];
                    coupling[n + axis][1] = point.attitude[1 + corner][axis][1];
                }
            }
        }

        /**
         * Eliminates every corner block into the Schur complement of the shared block, with {@code shift} added to
         * every primal diagonal entry, into {@link #cornerBlocks}, {@link #coupled} and {@link #schur}. Returns
         * whether the inertia is the one a minimizer has (positive on the primal unknowns, negative on the
         * multipliers), checked through the blocks: every corner's diagonal positive (then its block has the right
         * inertia) and the Schur complement's eigenvalue signs. Null when a factorization fails.
         */
        Boolean factor(double shift) {
            int n = active.length;
            int size = n + 2;
            int local = n + 6;
            double[][] matrix = new double[size + 6][];
            for (int row = 0; row < matrix.length; row++) {
                matrix[row] = shared[row].clone();
            }
            for (int index = 0; index < size; index++) {
                matrix[index][index] += shift;
            }
            boolean inertia = true;
            cornerBlocks = new Lu[cornerCount];
            coupled = new double[cornerCount][][];
            for (int corner = 0; corner < cornerCount; corner++) {
                double[][] block = new double[local][];
                for (int row = 0; row < local; row++) {
                    block[row] = blocks[corner][row].clone();
                }
                for (int index = 0; index < n; index++) {
                    block[index][index] += shift;
                }
                inertia &= cornerInertia(block, n);
                var lu = Lu.of(block, 0);
                if (lu == null) {
                    return null;
                }
                cornerBlocks[corner] = lu;
                double[][] coupling = couplings[corner];
                double[][] solved = new double[local][size];
                for (int column = 0; column < size; column++) {
                    double[] value = new double[local];
                    for (int row = 0; row < local; row++) {
                        value[row] = coupling[row][column];
                    }
                    value = lu.solve(value);
                    for (int row = 0; row < local; row++) {
                        solved[row][column] = value[row];
                    }
                }
                coupled[corner] = solved;
                for (int row = 0; row < size; row++) {
                    for (int column = 0; column < size; column++) {
                        double value = 0;
                        for (int k = 0; k < local; k++) {
                            value += coupling[k][row] * solved[k][column];
                        }
                        matrix[row][column] -= value;
                    }
                }
            }
            schur = Lu.of(matrix, 1.0e-14);
            if (schur == null) {
                return null;
            }
            return inertia && positive(matrix) == size;
        }
    }

    /**
     * Whether a corner block {@code [[D, S^T], [S, -delta]]} has {@code n} positive and six negative eigenvalues:
     * with D diagonal and nonsingular its inertia is D's plus that of {@code -delta - S D^-1 S^T} (Haynsworth).
     */
    private static boolean cornerInertia(double[][] block, int n) {
        int positive = 0;
        boolean definite = true;
        for (int index = 0; index < n; index++) {
            double value = block[index][index];
            if (value == 0 || !Double.isFinite(value)) {
                return false;
            }
            positive += value > 0 ? 1 : 0;
            definite &= value > 0;
        }
        if (definite) {
            return true;
        }
        double[][] schur = new double[6][6];
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 6; column++) {
                double value = row == column ? block[n + row][n + column] : 0;
                for (int index = 0; index < n; index++) {
                    value -= block[n + row][index] * block[index][n + column] / block[index][index];
                }
                schur[row][column] = value;
            }
        }
        return positive + positive(schur) == n;
    }

    /** Eigenvalues of a symmetric matrix above a relative rounding tolerance. */
    private static int positive(double[][] matrix) {
        double scale = 0;
        for (double[] row : matrix) {
            for (double value : row) {
                scale = Math.max(scale, Math.abs(value));
            }
        }
        int result = 0;
        for (double value : eigenvalues(matrix)) {
            result += value > 1.0e-12 * scale ? 1 : 0;
        }
        return result;
    }

    private void evaluate() {
        if (active == null && !initialize(hulls[0])) {
            fail("no active controls");
            return;
        }
        var point = new Iterate();
        lastResidual = point.worstResidual;
        lastStationarity = point.worstStationarity;
        if (!point.finite()) {
            retreat();
            return;
        }
        if (direction != null) {
            // A trial point: sufficient decrease of the barrier objective plus the penalized constraint violation.
            // Near the solution the merit changes by less than the rounding of the barrier sum, so an increase
            // within that rounding is no increase (as in IPOPT's line search).
            double merit = point.objective + penalty * point.violation;
            double base = baseObjective + penalty * baseViolation;
            double target = base + 1.0e-4 * alpha * descent + ROUNDOFF * (1 + Math.abs(base));
            if (!(merit <= target)) {
                if (correction == null && alpha == 1 && point.violation >= baseViolation && correct(point)) {
                    return;
                }
                correction = null;
                retreat();
                return;
            }
        }
        correction = null;
        basePitch = pitch;
        baseRoll = roll;
        baseFractions = fractions.clone();
        baseMultipliers = multipliers.clone();
        baseCorners = copy(corners);
        baseCornerMultipliers = copy(cornerMultipliers);
        baseLower = lower.clone();
        baseUpper = upper.clone();
        baseCornerLower = copy(cornerLower);
        baseCornerUpper = copy(cornerUpper);
        baseObjective = point.objective;
        baseViolation = point.violation;
        if (point.worstResidual <= Math.max(TOLERANCE, path > 1 ? PATH_TOLERANCE : 0)
                && point.worstStationarity <= Math.max(STATIONARITY, path > 1 ? PATH_TOLERANCE : 0)) {
            if (path > 1) {
                // Next stage of the central path from this point.
                path = Math.max(1, path / PATH_RATE);
                duals();
                direction = null;
                iterations = 0;
                evaluate();
                return;
            }
            // The exact system at the solution, for the implicit-function derivative.
            if (new Kkt(point, true).factor(0) == null) {
                schur = null;
            }
            converge();
            return;
        }
        if (Math.abs(pitch) > ATTITUDE_BOUND || Math.abs(roll) > ATTITUDE_BOUND) {
            fail("attitude bound");
            return;
        }
        if (++iterations > TRIALS) {
            stall();
            return;
        }
        var system = new Kkt(point, false);
        Boolean inertia = system.factor(0);
        // Inertia correction: shift the primal diagonal until the step is a descent direction of the barrier
        // problem (only while iterating; the converged system above is exact).
        for (double trial = shift == 0 ? 1.0e-4 : Math.max(1.0e-12, shift / 3);
                inertia == null || !inertia; trial *= 8) {
            if (trial > 1.0e12) {
                fail("KKT inertia correction");
                return;
            }
            inertia = system.factor(trial);
            shift = inertia != null && inertia ? trial : shift;
        }
        int n = active.length;
        int size = n + 2;
        int local = n + 6;
        double[] right = new double[size + 6];
        for (int index = 0; index < size; index++) {
            right[index] = -point.gradient[index];
        }
        for (int axis = 0; axis < 6; axis++) {
            right[size + axis] = -point.residual[0][axis];
        }
        double[][] cornerRights = new double[cornerCount][local];
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int index = 0; index < n; index++) {
                cornerRights[corner][index] = -point.cornerGradients[corner][index];
            }
            for (int axis = 0; axis < 6; axis++) {
                cornerRights[corner][n + axis] = -point.residual[1 + corner][axis];
            }
        }
        cornerDirections = new double[cornerCount][];
        direction = step(right, cornerRights, cornerDirections);
        if (direction == null) {
            fail("nonfinite Newton direction");
            return;
        }
        // Penalty: large enough that the step descends the merit (Byrd-Nocedal update). From the KKT rows,
        // d^T W d = -grad(objective) . d + lambda_new . r.
        double linear = 0;
        double curvature = 0;
        for (int index = 0; index < size; index++) {
            linear += point.objectiveGradient[index] * direction[index];
        }
        for (int axis = 0; axis < 6; axis++) {
            curvature += (multipliers[axis] + direction[size + axis]) * point.residual[0][axis];
        }
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int index = 0; index < n; index++) {
                linear += point.cornerObjectiveGradients[corner][index] * cornerDirections[corner][index];
            }
            for (int axis = 0; axis < 6; axis++) {
                curvature += (cornerMultipliers[corner][axis] + cornerDirections[corner][n + axis])
                    * point.residual[1 + corner][axis];
            }
        }
        curvature -= linear;
        if (point.violation > 0) {
            double needed = (linear + 0.5 * Math.max(0, curvature)) / (0.9 * point.violation);
            if (needed > penalty) {
                penalty = needed + 1.0e-3;
            }
        }
        descent = Math.min(0, linear - penalty * point.violation);
        // Bound multiplier steps of the primal-dual barrier, z_l -> tau / u and z_u -> tau / (1 - u) along the step.
        dualSteps = new double[2 * (1 + cornerCount)][n];
        dualAlpha = 1;
        for (int block = 0; block <= cornerCount; block++) {
            double weight = block == 0 ? point.tau : point.cornerTau;
            double[] low = block == 0 ? lower : cornerLower[block - 1];
            double[] high = block == 0 ? upper : cornerUpper[block - 1];
            for (int index = 0; index < n; index++) {
                double x = block == 0 ? fractions[active[index]] : corners[block - 1][index];
                double dx = block == 0 ? direction[2 + index] : cornerDirections[block - 1][index];
                double lowRoom = block == 0 ? lowerRoom(active[index], x) : x;
                double highRoom = block == 0 ? upperRoom(active[index], x) : 1 - x;
                double dl = weight / lowRoom - low[index] - low[index] / lowRoom * dx;
                double du = weight / highRoom - high[index] + high[index] / highRoom * dx;
                dualSteps[2 * block][index] = dl;
                dualSteps[2 * block + 1][index] = du;
                if (dl < 0) {
                    dualAlpha = Math.min(dualAlpha, 0.99 * low[index] / -dl);
                }
                if (du < 0) {
                    dualAlpha = Math.min(dualAlpha, 0.99 * high[index] / -du);
                }
            }
        }
        // Fraction to the boundary: every fraction stays strictly inside [0, 1].
        alpha = 1;
        for (int index = 0; index < n; index++) {
            double u = fractions[active[index]];
            double change = direction[2 + index];
            if (change < 0) {
                alpha = Math.min(alpha, 0.95 * lowerRoom(active[index], u) / -change);
            } else if (change > 0) {
                alpha = Math.min(alpha, 0.95 * upperRoom(active[index], u) / change);
            }
            for (int corner = 0; corner < cornerCount; corner++) {
                alpha = boundary(alpha, corners[corner][index], cornerDirections[corner][index]);
            }
        }
        double turn = Math.max(Math.abs(direction[0]), Math.abs(direction[1]));
        if (turn > 0.25) {
            alpha = Math.min(alpha, 0.25 / turn);
        }
        backtracks = 0;
        move();
    }

    /**
     * Second-order correction after a rejected full step whose constraint violation did not fall (the curves bend
     * within the step): the least-change correction {@code K [dx; dl] = [0; -r(x + d)]} with the base factorization,
     * tried once at the full step. False when it would leave the interior.
     */
    private boolean correct(Iterate point) {
        int n = active.length;
        int size = n + 2;
        int local = n + 6;
        double[] right = new double[size + 6];
        for (int axis = 0; axis < 6; axis++) {
            right[size + axis] = -point.residual[0][axis];
        }
        double[][] cornerRights = new double[cornerCount][local];
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int axis = 0; axis < 6; axis++) {
                cornerRights[corner][n + axis] = -point.residual[1 + corner][axis];
            }
        }
        double[][] cornerSteps = new double[cornerCount][];
        double[] shared = step(right, cornerRights, cornerSteps);
        if (shared == null) {
            return false;
        }
        for (int index = 0; index < n; index++) {
            double u = baseFractions[active[index]] + direction[2 + index] + shared[2 + index];
            if (!(lowerRoom(active[index], u) > 0 && upperRoom(active[index], u) > 0)) {
                return false;
            }
            for (int corner = 0; corner < cornerCount; corner++) {
                double v = baseCorners[corner][index] + cornerDirections[corner][index] + cornerSteps[corner][index];
                if (!(v > 0 && v < 1)) {
                    return false;
                }
            }
        }
        correction = shared;
        cornerCorrections = cornerSteps;
        move();
        return true;
    }

    /** The step's limit so that {@code value + alpha * change} keeps 5% of its distance to 0 and 1. */
    private static double boundary(double alpha, double value, double change) {
        if (change < 0) {
            return Math.min(alpha, 0.95 * value / -change);
        }
        if (change > 0) {
            return Math.min(alpha, 0.95 * (1 - value) / change);
        }
        return alpha;
    }

    /** A rejected trial point: halve the step from the last accepted iterate. */
    private void retreat() {
        if (direction == null) {
            fail("nonfinite initial iterate");
            return;
        }
        alpha /= 2;
        if (alpha < 1.0e-6 || ++backtracks > TRIALS) {
            stall();
            return;
        }
        move();
    }

    /**
     * No progress. An intermediate stage of the central path only guides the start, so the next stage takes over from
     * the last accepted iterate; on the final stage the solve fails.
     */
    private void stall() {
        if (path <= 1) {
            fail("final central-path stall");
            return;
        }
        path = Math.max(1, path / PATH_RATE);
        pitch = basePitch;
        roll = baseRoll;
        fractions = baseFractions.clone();
        multipliers = baseMultipliers.clone();
        corners = copy(baseCorners);
        cornerMultipliers = copy(baseCornerMultipliers);
        duals();
        direction = null;
        correction = null;
        iterations = 0;
        backtracks = 0;
        phase = Phase.STENCIL;
    }

    /**
     * Solves the KKT system with right-hand side {@code shared} (attitude, trim fractions, trim multipliers) and
     * {@code local} (each corner's fractions and multipliers) by the stored elimination: the shared unknowns from
     * {@code S z = b_0 - sum_c Y_c^T b_c} with {@code Y_c = K_c^-1 M_c} ({@code K_c} is symmetric), then each corner's
     * {@code K_c^-1 b_c - Y_c z} into {@code corners} when it is given. Null when the solution is not finite.
     */
    private double[] step(double[] shared, double[][] local, double[][] corners) {
        int size = active.length + 2;
        double[] right = shared.clone();
        double[][] partial = new double[cornerCount][];
        for (int corner = 0; corner < cornerCount; corner++) {
            partial[corner] = cornerBlocks[corner].solve(local[corner]);
            double[][] solved = coupled[corner];
            for (int column = 0; column < size; column++) {
                double sum = 0;
                for (int row = 0; row < solved.length; row++) {
                    sum += solved[row][column] * local[corner][row];
                }
                right[column] -= sum;
            }
        }
        double[] result = schur.solve(right);
        for (double value : result) {
            if (!Double.isFinite(value)) {
                return null;
            }
        }
        if (corners != null) {
            for (int corner = 0; corner < cornerCount; corner++) {
                double[] value = partial[corner];
                double[][] solved = coupled[corner];
                for (int row = 0; row < value.length; row++) {
                    for (int column = 0; column < size; column++) {
                        value[row] -= solved[row][column] * result[column];
                    }
                    if (!Double.isFinite(value[row])) {
                        return null;
                    }
                }
                corners[corner] = value;
            }
        }
        return result;
    }

    /**
     * Starting multipliers: each corner's least-squares fit of its own stationarity, then the trim's with the corners'
     * terms included.
     */
    private void initializeMultipliers(Iterate point) {
        int n = active.length;
        double[] total = new double[6];
        for (int corner = 0; corner < cornerCount; corner++) {
            double[][] jacobian = new double[6][n];
            for (int index = 0; index < n; index++) {
                for (int axis = 0; axis < 6; axis++) {
                    jacobian[axis][index] = point.slope.corners()[corner][index][axis];
                }
            }
            cornerMultipliers[corner] = leastSquaresMultipliers(jacobian, point.cornerObjectiveGradients[corner]);
            for (int axis = 0; axis < 6; axis++) {
                total[axis] += cornerMultipliers[corner][axis];
            }
        }
        double[][] jacobian = new double[6][n + 2];
        double[] gradient = point.objectiveGradient.clone();
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int axis = 0; axis < 6; axis++) {
                gradient[0] += point.attitude[1 + corner][axis][0] * cornerMultipliers[corner][axis];
                gradient[1] += point.attitude[1 + corner][axis][1] * cornerMultipliers[corner][axis];
            }
        }
        for (int index = 0; index < n; index++) {
            gradient[2 + index] -= dot(point.slope.body()[index], total);
            for (int axis = 0; axis < 6; axis++) {
                jacobian[axis][2 + index] = point.slope.trim()[index][axis];
            }
        }
        for (int axis = 0; axis < 6; axis++) {
            jacobian[axis][0] = point.attitude[0][axis][0];
            jacobian[axis][1] = point.attitude[0][axis][1];
        }
        multipliers = leastSquaresMultipliers(jacobian, gradient);
        baseMultipliers = multipliers.clone();
        baseCornerMultipliers = copy(cornerMultipliers);
    }

    /**
     * Bound multipliers at the trial point: the base plus the dual step, kept within a factor {@link #DUAL_BOUND} of
     * their central values {@code tau / u} and {@code tau / (1 - u)} at the trial fractions.
     */
    private void moveDuals() {
        int n = active.length;
        double tau = barrier * path;
        double cornerTau = cornerCount == 0 ? 0 : tau * CORNER_WEIGHT / cornerCount;
        lower = baseLower.clone();
        upper = baseUpper.clone();
        cornerLower = copy(baseCornerLower);
        cornerUpper = copy(baseCornerUpper);
        for (int block = 0; block <= cornerCount; block++) {
            double weight = block == 0 ? tau : cornerTau;
            double[] low = block == 0 ? lower : cornerLower[block - 1];
            double[] high = block == 0 ? upper : cornerUpper[block - 1];
            for (int index = 0; index < n; index++) {
                double x = block == 0 ? fractions[active[index]] : corners[block - 1][index];
                double lowRoom = block == 0 ? lowerRoom(active[index], x) : x;
                double highRoom = block == 0 ? upperRoom(active[index], x) : 1 - x;
                low[index] = Math.clamp(low[index] + dualAlpha * dualSteps[2 * block][index],
                    weight / (DUAL_BOUND * lowRoom), DUAL_BOUND * weight / lowRoom);
                high[index] = Math.clamp(high[index] + dualAlpha * dualSteps[2 * block + 1][index],
                    weight / (DUAL_BOUND * highRoom), DUAL_BOUND * weight / highRoom);
            }
        }
    }

    /** Central bound multipliers {@code tau / u}, {@code tau / (1 - u)} at the current fractions. */
    private void duals() {
        int n = active.length;
        double tau = barrier * path;
        double cornerTau = cornerCount == 0 ? 0 : tau * CORNER_WEIGHT / cornerCount;
        lower = new double[n];
        upper = new double[n];
        cornerLower = new double[cornerCount][n];
        cornerUpper = new double[cornerCount][n];
        for (int index = 0; index < n; index++) {
            double u = fractions[active[index]];
            lower[index] = tau / lowerRoom(active[index], u);
            upper[index] = tau / upperRoom(active[index], u);
            for (int corner = 0; corner < cornerCount; corner++) {
                double v = corners[corner][index];
                cornerLower[corner][index] = cornerTau / v;
                cornerUpper[corner][index] = cornerTau / (1 - v);
            }
        }
        baseLower = lower.clone();
        baseUpper = upper.clone();
        baseCornerLower = copy(cornerLower);
        baseCornerUpper = copy(cornerUpper);
    }

    /** The trial point {@code base + alpha * direction}, plus the second-order correction when one is pending. */
    private void move() {
        int n = active.length;
        int size = n + 2;
        pitch = basePitch + alpha * direction[0];
        roll = baseRoll + alpha * direction[1];
        fractions = baseFractions.clone();
        for (int index = 0; index < n; index++) {
            fractions[active[index]] += alpha * direction[2 + index];
        }
        multipliers = baseMultipliers.clone();
        for (int axis = 0; axis < 6; axis++) {
            multipliers[axis] += alpha * direction[size + axis];
        }
        corners = copy(baseCorners);
        cornerMultipliers = copy(baseCornerMultipliers);
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int index = 0; index < n; index++) {
                corners[corner][index] += alpha * cornerDirections[corner][index];
            }
            for (int axis = 0; axis < 6; axis++) {
                cornerMultipliers[corner][axis] += alpha * cornerDirections[corner][n + axis];
            }
        }
        moveDuals();
        if (correction != null) {
            pitch += correction[0];
            roll += correction[1];
            for (int index = 0; index < n; index++) {
                fractions[active[index]] += correction[2 + index];
                for (int corner = 0; corner < cornerCount; corner++) {
                    corners[corner][index] += cornerCorrections[corner][index];
                }
            }
        }
        phase = Phase.STENCIL;
    }

    private void converge() {
        headroom = hulls[0].headroom(new Trim.Fit(0, fractions));
        if (derivatives) {
            phase = Phase.VELOCITY;
            stencil = 0;
            return;
        }
        finish();
    }

    /**
     * The implicit-function derivative: {@code K dz/dp = -dF/dp} for each demand coordinate {@code p}, with
     * {@code F} the KKT conditions and {@code K} their converged Jacobian (factored in the last {@link #evaluate}).
     * Airflow (forward and vertical speed) and the heading rate move the hull, so their terms come from the shifted
     * hulls by forward differences; accelerations move only the required force, through the trim's equations and the
     * corners' support scale, by central differences on the converged hulls.
     */
    private void jacobian() {
        int n = active.length;
        int size = n + 2;
        double h = ANGLE_STEP;
        int count = headingDerivative ? 6 : 5;
        double[][] shared = new double[count][];
        double[][][] local = new double[count][][];
        Vec3 force = force(velocity());
        double[][] base = residuals(hulls[0], force);
        double[][] basePitchRow = residuals(hulls[1], force);
        double[][] baseRollRow = residuals(hulls[3], force);
        Slopes baseSlopes = slopes(hulls[0]);
        for (int component = 0; component < shifted.length / 3; component++) {
            // The heading rate shifts only the hull's rotation, never the required force.
            Vec3 shift = component == 0 ? forward : component == 1 ? new Vec3(0, 1, 0) : Vec3.ZERO;
            Vec3 moved = force(velocity().add(shift.scale(SPEED_STEP)));
            var center = shifted[component * 3];
            double[][] value = residuals(center, moved);
            double[][] pitchRow = residuals(shifted[component * 3 + 1], moved);
            double[][] rollRow = residuals(shifted[component * 3 + 2], moved);
            int blocks = value.length;
            double[][] rate = new double[blocks][6];
            double[][][] attitudeRate = new double[blocks][6][2];
            for (int block = 0; block < blocks; block++) {
                for (int axis = 0; axis < 6; axis++) {
                    rate[block][axis] = (value[block][axis] - base[block][axis]) / SPEED_STEP;
                    attitudeRate[block][axis][0] = ((pitchRow[block][axis] - value[block][axis])
                        - (basePitchRow[block][axis] - base[block][axis])) / (h * SPEED_STEP);
                    attitudeRate[block][axis][1] = ((rollRow[block][axis] - value[block][axis])
                        - (baseRollRow[block][axis] - base[block][axis])) / (h * SPEED_STEP);
                }
            }
            // The thrust term moves with the airflow: its gradient in the fraction and in attitude.
            double[] thrustRate = new double[n];
            double[][] thrustAttitudeRate = new double[n][2];
            for (int index = 0; index < n; index++) {
                int control = active[index];
                double before = force(hulls[0].column(control));
                double after = force(center.column(control));
                thrustRate[index] = (after - before) / SPEED_STEP;
                thrustAttitudeRate[index][0] = ((force(shifted[component * 3 + 1].column(control)) - after)
                    - (force(hulls[1].column(control)) - before)) / (h * SPEED_STEP);
                thrustAttitudeRate[index][1] = ((force(shifted[component * 3 + 2].column(control)) - after)
                    - (force(hulls[3].column(control)) - before)) / (h * SPEED_STEP);
            }
            int column = component < 2 ? component : 5;
            shared[column] = new double[size + 6];
            local[column] = new double[cornerCount][n + 6];
            right(shared[column], local[column], rate, attitudeRate,
                difference(slopes(center), baseSlopes, SPEED_STEP), thrustRate, thrustAttitudeRate);
        }
        // Acceleration enters only the required force.
        Vec3[] directions = {right, forward, new Vec3(0, 1, 0)};
        for (int axis = 0; axis < 3; axis++) {
            Vec3 delta = directions[axis].scale(mass * SPEED_STEP);
            double[][][] plus = new double[5][][];
            double[][][] minus = new double[5][][];
            for (int index = 0; index < 5; index++) {
                plus[index] = residuals(hulls[index], force.add(delta));
                minus[index] = residuals(hulls[index], force.subtract(delta));
            }
            int blocks = plus[0].length;
            double[][] rate = new double[blocks][6];
            double[][][] attitudeRate = new double[blocks][6][2];
            for (int block = 0; block < blocks; block++) {
                for (int row = 0; row < 6; row++) {
                    rate[block][row] = (plus[0][block][row] - minus[0][block][row]) / (2 * SPEED_STEP);
                    attitudeRate[block][row][0] = ((plus[1][block][row] - plus[2][block][row])
                        - (minus[1][block][row] - minus[2][block][row])) / (4 * h * SPEED_STEP);
                    attitudeRate[block][row][1] = ((plus[3][block][row] - plus[4][block][row])
                        - (minus[3][block][row] - minus[4][block][row])) / (4 * h * SPEED_STEP);
                }
            }
            shared[2 + axis] = new double[size + 6];
            local[2 + axis] = new double[cornerCount][n + 6];
            right(shared[2 + axis], local[2 + axis], rate, attitudeRate, null, null, null);
        }
        double[][] solved = new double[count][];
        boolean complete = schur != null;
        for (int column = 0; column < count && complete; column++) {
            solved[column] = step(shared[column], local[column], null);
            complete = solved[column] != null;
        }
        double[][] jacobian = new double[2 + fractions.length][4];
        double[] vertical = new double[2 + fractions.length];
        double[] heading = headingDerivative ? new double[2 + fractions.length] : null;
        if (complete) {
            if (heading != null) {
                heading[0] = solved[5][0];
                heading[1] = solved[5][1];
                for (int index = 0; index < n; index++) {
                    heading[2 + active[index]] = solved[5][2 + index];
                }
            }
            for (int demandAxis = 0; demandAxis < 4; demandAxis++) {
                jacobian[0][demandAxis] = solved[demandAxis][0];
                jacobian[1][demandAxis] = solved[demandAxis][1];
                for (int index = 0; index < n; index++) {
                    jacobian[2 + active[index]][demandAxis] = solved[demandAxis][2 + index];
                }
            }
            vertical[0] = solved[4][0];
            vertical[1] = solved[4][1];
            for (int index = 0; index < n; index++) {
                vertical[2 + active[index]] = solved[4][2 + index];
            }
        }
        solution = new Solution(demand, pitch, roll, fractions, headroom, false, complete ? jacobian : null,
            complete ? vertical : null, complete ? heading : null);
        finish();
    }

    /**
     * Right-hand side {@code -dF/dp} of one demand coordinate, from the rates of every block's residual and attitude
     * Jacobian, of the slopes ({@code slopeRate}, null when the hull does not move) and of the thrust magnitudes.
     */
    private void right(double[] shared, double[][] local, double[][] rate, double[][][] attitudeRate, Slopes slopeRate,
                       double[] thrustRate, double[][] thrustAttitudeRate) {
        int n = active.length;
        int size = n + 2;
        double[] total = new double[6];
        for (double[] value : cornerMultipliers) {
            for (int axis = 0; axis < 6; axis++) {
                total[axis] += value[axis];
            }
        }
        for (int block = 0; block < rate.length; block++) {
            double[] lambda = block == 0 ? multipliers : cornerMultipliers[block - 1];
            for (int axis = 0; axis < 6; axis++) {
                shared[0] -= lambda[axis] * attitudeRate[block][axis][0];
                shared[1] -= lambda[axis] * attitudeRate[block][axis][1];
            }
        }
        for (int axis = 0; axis < 6; axis++) {
            shared[size + axis] = -rate[0][axis];
        }
        for (int corner = 0; corner < cornerCount; corner++) {
            for (int axis = 0; axis < 6; axis++) {
                local[corner][n + axis] = -rate[1 + corner][axis];
            }
        }
        if (slopeRate == null) {
            return;
        }
        for (int index = 0; index < n; index++) {
            double u = fractions[active[index]];
            shared[0] -= u * thrustAttitudeRate[index][0];
            shared[1] -= u * thrustAttitudeRate[index][1];
            shared[2 + index] = -(thrustRate[index] + dot(slopeRate.trim()[index], multipliers)
                - dot(slopeRate.body()[index], total));
            for (int corner = 0; corner < cornerCount; corner++) {
                local[corner][index] = -dot(slopeRate.corners()[corner][index], cornerMultipliers[corner]);
            }
        }
    }

    private void finish() {
        if (solution == null) {
            solution = new Solution(demand, pitch, roll, fractions, headroom, false, null, null);
        }
        double bank = Math.toRadians(settings.bankDegrees());
        if (fractionLower != null) {
            admitted = Math.abs(pitch) <= bank && Math.abs(roll) <= bank
                && TrimGrid.within(fractions, fractionLower, fractionUpper);
            solution = new Solution(demand, pitch, roll, fractions, headroom, admitted, solution.jacobian(),
                solution.vertical(), solution.heading());
            phase = Phase.DONE;
            return;
        }
        if (admission && Math.abs(pitch) <= bank && Math.abs(roll) <= bank
                && (admissionReserve != null || headroom >= settings.reserve())) {
            phase = Phase.ADMISSION;
            reserveCheck = null;
            return;
        }
        phase = Phase.DONE;
    }

    /**
     * One simultaneous reserve corner per work item, each seeded from the matching corner's fractions of the solve
     * (an exact solution of the shaping box's corner, which is the admitted box's or just outside it), so a corner
     * usually needs one sweep; stops at the first miss. Corrections stay in the airframe's plane
     * ({@link Trim#planeAxes()}).
     */
    private void admit() {
        var hull = hulls[0];
        if (reserveCheck == null) {
            Vec3[] axes = hull.planeAxes();
            var box = admissionReserve == null ? Reserve.trim(settings.reserve()) : admissionReserve;
            reserveCheck = hull.new ReserveCheck(force(velocity()), Vec3.ZERO, box, seeds(), axes[0], axes[1]);
        }
        if (!reserveCheck.step()) {
            return;
        }
        if (reserveCheck.admitted()) {
            admitted = true;
            solution = new Solution(solution.demand(), solution.pitch(), solution.roll(), solution.fractions(),
                solution.headroom(), true, solution.jacobian(), solution.vertical(), solution.heading());
        }
        phase = Phase.DONE;
    }

    /** Seeds for the admission's 32 corners: the solve's fractions of the corner with the same signs. */
    private double[][] seeds() {
        double[][] result = new double[32][];
        for (int corner = 0; corner < 32; corner++) {
            if (cornerCount == 0) {
                result[corner] = fractions.clone();
                continue;
            }
            int index = 0;
            for (int k = 0; k < cornerAxes.length; k++) {
                index |= ((corner >> cornerAxes[k]) & 1) << k;
            }
            double[] seed = new double[fractions.length];
            for (int control = 0; control < active.length; control++) {
                seed[active[control]] = corners[index][control];
            }
            result[corner] = seed;
        }
        return result;
    }

    private void fail(String reason) {
        failure = reason;
        solution = null;
        failed = true;
        phase = Phase.DONE;
    }

    String diagnostics() {
        return "failure=" + failure + " iterations=" + iterations + " path=" + path + " alpha=" + alpha
            + " backtracks=" + backtracks + " residual=" + lastResidual + " stationarity=" + lastStationarity
            + " pitch=" + pitch + " roll=" + roll + " fractions=" + java.util.Arrays.toString(fractions);
    }

    boolean done() {
        return phase == Phase.DONE;
    }

    /** The converged trim, admitted or not; null when no interior balance was found. */
    Solution solution() {
        if (phase != Phase.DONE) {
            throw new IllegalStateException("Trim solve is incomplete");
        }
        return failed ? null : solution;
    }

    /** The center force hull at the converged trim, for joint force and moment checks. */
    Trim hull() {
        return hulls[0];
    }

    /** Trim-map view: the admitted trim as a witnessed point, or null. */
    @Override
    public TrimMap.Point result() {
        var value = solution();
        if (value == null || !admitted) {
            return null;
        }
        return new TrimMap.Point(Math.max(0, demand.speed()), demand.verticalSpeed(),
            demand.lateralAcceleration(), value.orientation(forward), value.fractions(),
            Math.max(value.headroom(), Double.MIN_NORMAL));
    }

    /**
     * Every block's residual on one hull with required world force {@code force}: index 0 the trim's own equations
     * (world force rows), {@code 1 + c} corner c's equation relative to the trim (body force rows).
     */
    private double[][] residuals(Trim hull, Vec3 force) {
        double[][] result = new double[1 + cornerCount][];
        result[0] = hull.error(force, Vec3.ZERO, fractions);
        if (cornerCount == 0) {
            return result;
        }
        int n = active.length;
        double[][] trim = new double[n][];
        for (int index = 0; index < n; index++) {
            trim[index] = hull.curve(active[index]).value(fractions[active[index]]);
        }
        Vec3[] axes = hull.planeAxes();
        double support = scale(force.dot(axes[0]) / weight);
        double longitudinal = scale(force.dot(axes[1]) / weight);
        for (int corner = 0; corner < cornerCount; corner++) {
            double[] sum = new double[6];
            for (int index = 0; index < n; index++) {
                double[] value = hull.curve(active[index]).value(corners[corner][index]);
                for (int axis = 0; axis < 6; axis++) {
                    sum[axis] += value[axis] - trim[index][axis];
                }
            }
            double[] value = body(hull, sum);
            double[] offset = offset(hull, axes, support, longitudinal, corner);
            for (int axis = 0; axis < 6; axis++) {
                value[axis] -= offset[axis];
            }
            result[1 + corner] = value;
        }
        return result;
    }

    private double[] offset(Trim hull, Vec3 force, int corner) {
        Vec3[] axes = hull.planeAxes();
        return offset(hull, axes, scale(force.dot(axes[0]) / weight), scale(force.dot(axes[1]) / weight), corner);
    }

    /**
     * Corner c's normalized wrench offset in body axes: {@code +-scale * reserve} along the plane's lift normal and
     * forward axis, {@code +-reserve} on each body moment ({@link Trim.ReserveCheck} at zero torque).
     */
    private double[] offset(Trim hull, Vec3[] axes, double support, double longitudinal, int corner) {
        Vec3 force = Vec3.ZERO;
        double[] result = new double[6];
        for (int k = 0; k < cornerAxes.length; k++) {
            double value = ((corner >> k) & 1) == 0 ? -cornerReserve[k] : cornerReserve[k];
            switch (cornerAxes[k]) {
                case 0 -> force = force.add(axes[0].scale(value * support));
                case 1 -> force = force.add(axes[1].scale(value * longitudinal));
                default -> result[cornerAxes[k] + 1] = value;
            }
        }
        Vec3 body = hull.state().local(force);
        result[0] = body.x;
        result[1] = body.y;
        result[2] = body.z;
        return result;
    }

    /**
     * Smooth, never smaller stand-in for the admission's {@code max(1, |x|)}: {@code sqrt(smax(1, x^2))}, exact away
     * from {@code |x| = 1} and at most {@code sqrt(1 + eps/2)} there.
     */
    private static double scale(double x) {
        double square = x * x;
        return Math.sqrt(0.5 * (1 + square + Math.sqrt((1 - square) * (1 - square)
            + SUPPORT_SMOOTHING * SUPPORT_SMOOTHING)));
    }

    /** A normalized wrench (world force rows) with its force rows in the hull's body frame. */
    private static double[] body(Trim hull, double[] wrench) {
        Vec3 local = hull.state().local(new Vec3(wrench[0], wrench[1], wrench[2]));
        return new double[] {local.x, local.y, local.z, wrench[3], wrench[4], wrench[5]};
    }

    private Slopes slopes(Trim hull) {
        int n = active.length;
        double[][] trim = new double[n][];
        double[][] body = new double[n][];
        double[][][] corner = new double[cornerCount][n][];
        for (int index = 0; index < n; index++) {
            var curve = hull.curve(active[index]);
            trim[index] = curve.slope(fractions[active[index]]);
            body[index] = body(hull, trim[index]);
            for (int c = 0; c < cornerCount; c++) {
                corner[c][index] = body(hull, curve.slope(corners[c][index]));
            }
        }
        return new Slopes(trim, body, corner);
    }

    /** The curves' second derivatives in the layout of {@link Slopes}. */
    private Slopes curvatures(Trim hull) {
        int n = active.length;
        double[][] trim = new double[n][];
        double[][] body = new double[n][];
        double[][][] corner = new double[cornerCount][n][];
        for (int index = 0; index < n; index++) {
            var curve = hull.curve(active[index]);
            trim[index] = curve.curvature(fractions[active[index]]);
            body[index] = body(hull, trim[index]);
            for (int c = 0; c < cornerCount; c++) {
                corner[c][index] = body(hull, curve.curvature(corners[c][index]));
            }
        }
        return new Slopes(trim, body, corner);
    }

    /** {@code (after - before) / step}, entry by entry. */
    private static Slopes difference(Slopes after, Slopes before, double step) {
        return new Slopes(difference(after.trim(), before.trim(), step), difference(after.body(), before.body(), step),
            difference(after.corners(), before.corners(), step));
    }

    private static double[][][] difference(double[][][] after, double[][][] before, double step) {
        double[][][] result = new double[after.length][][];
        for (int index = 0; index < after.length; index++) {
            result[index] = difference(after[index], before[index], step);
        }
        return result;
    }

    private static double[][] difference(double[][] after, double[][] before, double step) {
        double[][] result = new double[after.length][];
        for (int index = 0; index < after.length; index++) {
            result[index] = new double[after[index].length];
            for (int axis = 0; axis < after[index].length; axis++) {
                result[index][axis] = (after[index][axis] - before[index][axis]) / step;
            }
        }
        return result;
    }

    private double lowerRoom(int control, double fraction) {
        return fraction - (fractionLower == null ? 0 : fractionLower[control]);
    }

    private double upperRoom(int control, double fraction) {
        return 1 - (fractionUpper == null ? 0 : fractionUpper[control]) - fraction;
    }

    /** d/du of {@code -w [ln u + ln(1 - u)]}. */
    private static double barrierSlope(double u, double w) {
        return -w / u + w / (1 - u);
    }

    /** {@code -w [ln u + ln(1 - u)]}. */
    private static double barrierValue(double u, double w) {
        return -w * (Math.log(u) + Math.log(1 - u));
    }

    /** d2/du2 of {@code -w [ln u + ln(1 - u)]}. */
    private static double barrierCurvature(double u, double w) {
        return w / (u * u) + w / ((1 - u) * (1 - u));
    }

    private static double[][] copy(double[][] values) {
        double[][] result = new double[values.length][];
        for (int index = 0; index < values.length; index++) {
            result[index] = values[index] == null ? null : values[index].clone();
        }
        return result;
    }

    /** Magnitude of a normalized column's force part (in weights). */
    private static double force(double[] column) {
        return Math.sqrt(column[0] * column[0] + column[1] * column[1] + column[2] * column[2]);
    }

    private static boolean contains(int[] values, int value) {
        for (int candidate : values) {
            if (candidate == value) {
                return true;
            }
        }
        return false;
    }

    private static double norm(double[] values) {
        return Math.sqrt(dot(values, values));
    }

    private static double dot(double[] left, double[] right) {
        double result = 0;
        for (int index = 0; index < left.length; index++) {
            result += left[index] * right[index];
        }
        return result;
    }

    private static double max(double[] values) {
        double result = 0;
        for (double value : values) {
            result = Math.max(result, Math.abs(value));
        }
        return result;
    }

    /** LU factorization with partial pivoting, for one matrix and many right-hand sides. */
    private static final class Lu {
        private final double[][] a;
        private final int[] order;

        private Lu(double[][] a, int[] order) {
            this.a = a;
            this.order = order;
        }

        /**
         * Null when a pivot is not above {@code tolerance} times the largest entry (or not finite). A zero tolerance
         * accepts any nonzero pivot: the corner blocks' regularized multiplier rows are legitimately tiny.
         */
        static Lu of(double[][] matrix, double tolerance) {
            int size = matrix.length;
            double[][] a = new double[size][];
            double scale = 0;
            for (int row = 0; row < size; row++) {
                a[row] = matrix[row].clone();
                for (double value : a[row]) {
                    scale = Math.max(scale, Math.abs(value));
                }
            }
            int[] order = new int[size];
            for (int row = 0; row < size; row++) {
                order[row] = row;
            }
            for (int column = 0; column < size; column++) {
                int pivot = column;
                for (int row = column + 1; row < size; row++) {
                    if (Math.abs(a[row][column]) > Math.abs(a[pivot][column])) {
                        pivot = row;
                    }
                }
                double value = Math.abs(a[pivot][column]);
                if (!Double.isFinite(value) || value <= tolerance * Math.max(scale, 1.0e-300) || value == 0) {
                    return null;
                }
                double[] swap = a[pivot];
                a[pivot] = a[column];
                a[column] = swap;
                int index = order[pivot];
                order[pivot] = order[column];
                order[column] = index;
                for (int row = column + 1; row < size; row++) {
                    double factor = a[row][column] / a[column][column];
                    a[row][column] = factor;
                    if (factor == 0) {
                        continue;
                    }
                    for (int k = column + 1; k < size; k++) {
                        a[row][k] -= factor * a[column][k];
                    }
                }
            }
            return new Lu(a, order);
        }

        double[] solve(double[] right) {
            int size = a.length;
            double[] x = new double[size];
            for (int row = 0; row < size; row++) {
                double value = right[order[row]];
                for (int k = 0; k < row; k++) {
                    value -= a[row][k] * x[k];
                }
                x[row] = value;
            }
            for (int row = size - 1; row >= 0; row--) {
                double value = x[row];
                for (int k = row + 1; k < size; k++) {
                    value -= a[row][k] * x[k];
                }
                x[row] = value / a[row][row];
            }
            return x;
        }
    }

    /** Eigenvalues of a symmetric matrix by cyclic Jacobi rotations. */
    static double[] eigenvalues(double[][] matrix) {
        int size = matrix.length;
        double[][] a = new double[size][];
        for (int row = 0; row < size; row++) {
            a[row] = matrix[row].clone();
        }
        for (int sweep = 0; sweep < 100; sweep++) {
            double off = 0;
            for (int p = 0; p < size; p++) {
                for (int q = p + 1; q < size; q++) {
                    off += a[p][q] * a[p][q];
                }
            }
            if (off < 1.0e-30) {
                break;
            }
            for (int p = 0; p < size; p++) {
                for (int q = p + 1; q < size; q++) {
                    if (a[p][q] == 0) {
                        continue;
                    }
                    double theta = (a[q][q] - a[p][p]) / (2 * a[p][q]);
                    double t = Math.signum(theta) / (Math.abs(theta) + Math.sqrt(theta * theta + 1));
                    if (theta == 0) {
                        t = 1;
                    }
                    double c = 1 / Math.sqrt(t * t + 1);
                    double s = t * c;
                    for (int k = 0; k < size; k++) {
                        double kp = a[k][p];
                        double kq = a[k][q];
                        a[k][p] = c * kp - s * kq;
                        a[k][q] = s * kp + c * kq;
                    }
                    for (int k = 0; k < size; k++) {
                        double pk = a[p][k];
                        double qk = a[q][k];
                        a[p][k] = c * pk - s * qk;
                        a[q][k] = s * pk + c * qk;
                    }
                }
            }
        }
        double[] result = new double[size];
        for (int index = 0; index < size; index++) {
            result[index] = a[index][index];
        }
        java.util.Arrays.sort(result);
        return result;
    }

    /** Multipliers minimizing |gradient + A^T lambda| at a starting point. */
    private static double[] leastSquaresMultipliers(double[][] jacobian, double[] gradient) {
        double[][] normal = new double[6][6];
        double[] right = new double[6];
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 6; column++) {
                normal[row][column] = dot(jacobian[row], jacobian[column]);
            }
            normal[row][row] += 1.0e-9;
            right[row] = -dot(jacobian[row], gradient);
        }
        double[][] solved = solve(normal, new double[][] {right});
        return solved == null ? new double[6] : solved[0];
    }

    /** Dense Gaussian elimination with partial pivoting; each right-hand side is one array. */
    static double[][] solve(double[][] matrix, double[][] rights) {
        int size = matrix.length;
        double[][] a = new double[size][];
        for (int row = 0; row < size; row++) {
            a[row] = matrix[row].clone();
        }
        double[][] b = new double[rights.length][];
        for (int index = 0; index < rights.length; index++) {
            b[index] = rights[index].clone();
        }
        double scale = 0;
        for (double[] row : a) {
            for (double value : row) {
                scale = Math.max(scale, Math.abs(value));
            }
        }
        for (int column = 0; column < size; column++) {
            int pivot = column;
            for (int row = column + 1; row < size; row++) {
                if (Math.abs(a[row][column]) > Math.abs(a[pivot][column])) {
                    pivot = row;
                }
            }
            if (Math.abs(a[pivot][column]) <= 1.0e-14 * Math.max(scale, 1.0e-300)) {
                return null;
            }
            double[] swap = a[pivot];
            a[pivot] = a[column];
            a[column] = swap;
            for (double[] vector : b) {
                double value = vector[pivot];
                vector[pivot] = vector[column];
                vector[column] = value;
            }
            for (int row = column + 1; row < size; row++) {
                double factor = a[row][column] / a[column][column];
                if (factor == 0) {
                    continue;
                }
                for (int index = column; index < size; index++) {
                    a[row][index] -= factor * a[column][index];
                }
                for (double[] vector : b) {
                    vector[row] -= factor * vector[column];
                }
            }
        }
        for (double[] vector : b) {
            for (int row = size - 1; row >= 0; row--) {
                double value = vector[row];
                for (int index = row + 1; index < size; index++) {
                    value -= a[row][index] * vector[index];
                }
                vector[row] = value / a[row][row];
            }
        }
        return b;
    }
}
