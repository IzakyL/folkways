package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Resumable discrete allocation. A step evaluates at most two parts (a part at every input level counting as one),
 * regardless of aircraft size.
 *
 * <p>Each control's one-tick wrench is tabulated at all 16 input levels: the exact model, whatever its parts do
 * between levels (a propeller's dead zone in axial inflow, the transmission's last step, parts with different dead
 * zones on one control). The continuous fit works on a local linear model of that table: the secant over
 * {@link #WINDOW} levels either side of the control's operating point (its feed-forward, else its previous
 * command), with its intercept moved to the required wrench, on the whole range [0, 1]. Where that secant is flat
 * (deep in a dead zone, where nothing below changes the wrench) the secant up to full input stands in, since the
 * only authority such a control has is upward. Quantization then picks, per control, between the two adjacent
 * levels that bracket the fitted point on that line, the one whose tabulated wrench is closest, and carries the
 * difference to the next cycle (error diffusion), so alternating adjacent levels deliver the polyline between them
 * on average. Only adjacent levels: the actuator averages the commands into its state before the part turns that
 * state into a wrench, so levels further apart across a dead zone's corner would average into the dead zone.
 */
final class Allocation {
    /** Levels either side of the operating point that the local secant spans. */
    static final int WINDOW = 2;
    /** A secant below this fraction of the full-range chord counts as flat. */
    private static final double FLAT = 0.1;
    private static final int LEVELS = ControlCurve.LEVELS;
    private final CraftModel model;
    private final double torqueWeight;
    private final double lateralWeight;
    private final boolean bootstrap;
    private final int[] warm;
    private final int[] seed;
    private final int[] zero;
    private final double[][] columns;
    /** Per control: weighted intercept of its local line, now and one tick later along the reference. */
    private final double[][] offsets;
    private final double[][] nextOffsets;
    /** Per control and level: unweighted one-tick wrench change from level 0, now and at {@link #next}. */
    private final double[][][] tables;
    private final double[][][] laterTables;
    private final double[] fractions;
    private final double[] quantizationError;
    /** Per level, scratch for quantization: distance to the fitted point and position along the local line. */
    private final double[] levelCosts = new double[LEVELS];
    private final double[] levelPositions = new double[LEVELS];
    private final double[] preferred;
    private boolean feasibleSeed;
    private double[] feedForward;
    private double[] rates;
    private double[] leadTimes;
    private double[] wrenchRate;
    private double[] equalization;
    private List<double[]> actuators;
    private final double[] actual;
    private final double[] drift;
    private CraftModel.Wrench actualEffect = CraftModel.Wrench.ZERO;
    private CraftModel.Wrench nextEffect = CraftModel.Wrench.ZERO;
    private final double[][] nextColumns;
    private CraftModel.State next;
    private double[] leadSeconds;
    private boolean preserveCoupledSeed;
    private boolean limited;
    private PriorityFit priorityFit;
    private final CraftModel.Wrench[] zeroWrenches;
    private final double[] residual = new double[6];
    private int preparation;
    private int cursor;
    private int iteration;
    private int affectedCursor;
    private int seedBest;
    private double seedCost;
    private double seedBestFraction;
    private CraftModel.Wrench zeroTotal;
    /** Zero-input wrench of every part at {@link #next} (same actuator states), for its rate in the lead. */
    private CraftModel.Wrench nextZero = CraftModel.Wrench.ZERO;
    private CraftModel.Wrench seedTotal;
    private boolean useSeed;
    private boolean warmRefinement;
    private boolean copyingWarm;
    private List<double[]> response;
    private final List<List<Integer>> affected;
    private final int[] input;
    private final CraftModel.Wrench[] wrenches;
    private CraftModel.State state;
    private CraftModel.Environment environment;
    private double[] required;
    private double length;
    private CraftModel.Wrench total;
    private CraftModel.Wrench baseline;
    private CraftModel.Wrench candidate;
    private int copy;
    private int initialize;
    private int pass;
    private int point;
    private int part;
    private int value;
    private int best;
    private Cost cost;
    private double momentTolerance = Double.POSITIVE_INFINITY;
    private net.minecraft.world.phys.Vec3 priorityUp;
    private net.minecraft.world.phys.Vec3 priorityForward;
    private double forceTolerance;
    private final double[] quantization = new double[6];
    private final double[] pointQuantum = new double[6];
    private int stage;
    private int[] source;
    private IntUnaryOperator constraint;
    private boolean responseCache;
    private int freeAxes;
    private int pinnedAxes;
    private long generation;
    private long evaluations;
    private final CraftModel.Wrench[][] propellerCache;
    private final long[][] propellerGeneration;

    Allocation(CraftModel model) {
        this(model, 1, 1, true);
    }

    Allocation(CraftModel model, double torqueWeight, double lateralWeight) {
        this(model, torqueWeight, lateralWeight, false);
    }

    private Allocation(CraftModel model, double torqueWeight, double lateralWeight, boolean bootstrap) {
        this.model = model;
        this.bootstrap = bootstrap;
        this.torqueWeight = torqueWeight;
        this.lateralWeight = lateralWeight;
        input = new int[model.points().size()];
        warm = new int[input.length];
        seed = new int[input.length];
        zero = new int[input.length];
        columns = new double[input.length][6];
        offsets = new double[input.length][6];
        nextOffsets = new double[input.length][6];
        tables = new double[input.length][LEVELS][6];
        laterTables = new double[input.length][LEVELS][6];
        fractions = new double[input.length];
        quantizationError = new double[input.length];
        preferred = new double[input.length];
        actual = new double[input.length];
        drift = new double[input.length];
        nextColumns = new double[input.length][6];
        zeroWrenches = new CraftModel.Wrench[model.parts().size()];
        wrenches = new CraftModel.Wrench[model.parts().size()];
        propellerCache = new CraftModel.Wrench[model.parts().size()][];
        propellerGeneration = new long[model.parts().size()][];
        affected = new ArrayList<>();
        for (int point = 0; point < input.length; point++) {
            affected.add(new ArrayList<>());
        }
        for (int index = 0; index < model.parts().size(); index++) {
            var part = model.parts().get(index);
            if (part instanceof CraftModel.Propeller propeller) {
                affect(propeller.point(), index);
            } else if (part instanceof CraftModel.Flywheel wheel) {
                affect(wheel.point(), index);
            } else if (part instanceof CraftModel.SmartPropeller smart) {
                affect(smart.propeller().point(), index);
            } else if (part instanceof CraftModel.Wheel wheel) {
                affect(wheel.brake(), index);
                affect(wheel.left(), index);
                affect(wheel.right(), index);
            } else if (part instanceof CraftModel.Balloon balloon) {
                for (var gas : balloon.gases()) {
                    for (int point : gas.points()) {
                        affect(point, index);
                    }
                }
            }
        }
    }

    private void affect(int point, int part) {
        if (point >= 0 && !affected.get(point).contains(part)) {
            affected.get(point).add(part);
        }
    }

    /**
     * The levels a control's local line spans around its operating fraction: {@link #WINDOW} either side, or up to
     * full input where that secant is flat beside a full-range effect (below a dead zone's corner).
     */
    private int[] window(double[][] table, double operating) {
        int center = (int) Math.round(operating * (LEVELS - 1));
        int low = Math.max(0, center - WINDOW);
        int high = Math.min(LEVELS - 1, center + WINDOW);
        if (weighted(secant(table, new int[] {low, high})) < FLAT * weighted(secant(table, new int[] {0, LEVELS - 1}))) {
            low = Math.min(center, LEVELS - 2);
            high = LEVELS - 1;
        }
        return new int[] {low, high};
    }

    /** Change per unit fraction between the window's two levels. */
    private static double[] secant(double[][] table, int[] window) {
        double[] result = new double[6];
        double span = (window[1] - window[0]) / (double) (LEVELS - 1);
        for (int axis = 0; axis < 6; axis++) {
            result[axis] = (table[window[1]][axis] - table[window[0]][axis]) / span;
        }
        return result;
    }

    private double weighted(double[] values) {
        double result = 0;
        for (int axis = 0; axis < 6; axis++) {
            result += Math.pow(values[axis] * weight(axis), 2);
        }
        return Math.sqrt(result);
    }

    CraftModel.Wrench steadyWrench(CraftModel.State body, CraftModel.Environment env, int[] values) {
        if (state != body || environment != env) {
            generation++;
            state = body;
            environment = env;
        }
        var result = CraftModel.Wrench.ZERO;
        for (int index = 0; index < model.parts().size(); index++) {
            result = result.add(evaluate(index, values));
        }
        return result;
    }

    double[] effect(int point, int value, CraftModel.State body, CraftModel.Environment env) {
        var baseline = CraftModel.Wrench.ZERO;
        var changed = CraftModel.Wrench.ZERO;
        input[point] = 0;
        for (int index : affected.get(point)) {
            var part = model.parts().get(index);
            baseline = baseline.add(responseCache ? evaluate(index, input)
                : part.wrench(body, part.steadyTargets(input, body), env, 0.05 / env.substeps()));
        }
        input[point] = value;
        for (int index : affected.get(point)) {
            var part = model.parts().get(index);
            changed = changed.add(responseCache ? evaluate(index, input)
                : part.wrench(body, part.steadyTargets(input, body), env, 0.05 / env.substeps()));
        }
        input[point] = 0;
        double[] difference = changed.values();
        double[] zero = baseline.values();
        for (int axis = 0; axis < difference.length; axis++) {
            difference[axis] -= zero[axis];
        }
        return difference;
    }

    private record Cost(double momentViolation, double supportViolation, double tracking,
        double speed) implements Comparable<Cost> {
        @Override
        public int compareTo(Cost other) {
            int order = Double.compare(momentViolation, other.momentViolation);
            if (order == 0) {
                order = Double.compare(supportViolation, other.supportViolation);
            }
            if (order == 0) {
                order = Double.compare(tracking, other.tracking);
            }
            return order == 0 ? Double.compare(speed, other.speed) : order;
        }
    }

    /** Free axes are carried by the gear; pinned axes keep the passive wrench unchanged. */
    void contactSupported(int free, int pinned) {
        freeAxes = free;
        pinnedAxes = pinned;
    }

    static int tireAxes(CraftModel model) {
        int side = Math.abs(model.forward().x) > Math.abs(model.forward().z) ? 2 : 0;
        return 1 << side | 1 << 4;
    }

    static int gearAxes() {
        return 1 << 3 | 1 << 5;
    }

    void flightPriority(net.minecraft.world.phys.Vec3 up, net.minecraft.world.phys.Vec3 forward, double tolerance) {
        priorityUp = up;
        priorityForward = forward;
        forceTolerance = tolerance;
    }

    /** Each part's actuator state to allocate one tick from; null (whole or per part) allocates its steady state. */
    void response(List<double[]> states) {
        response = states;
    }

    /**
     * Reference feed-forward for the next {@link #begin}: the bounded fit stays closest to {@code fractions}
     * (instead of the previous cycle's command), so it allocates only the correction around the reference. The
     * fitted fractions are then led along the reference before quantization: control {@code i} by
     * {@code leadTimes[i]} of its rate, which is the reference's fraction {@code rates} made consistent with the
     * required body {@code wrenchRate} (force, then torque, per second) and the change of the columns along the
     * reference (with {@link #equalize}'s next state): the least-norm change {@code C+ (dW/dt - dC/dt u - C r)}
     * is added to {@code r}. Where the reference fractions follow their own trim path this changes nothing; where
     * the attitude leaves the trim (the pad blend) it supplies the missing rates. Null rates disable the lead.
     */
    void feedForward(double[] fractions, double[] rates, double[] leadTimes, double[] wrenchRate) {
        feedForward = fractions == null ? null : fractions.clone();
        this.rates = rates == null ? null : rates.clone();
        this.leadTimes = leadTimes == null ? null : leadTimes.clone();
        this.wrenchRate = wrenchRate == null ? null : wrenchRate.clone();
    }

    /** Rates of the fitted fractions along the reference (see {@link #feedForward}). */
    private double[] leadRates() {
        double[] result = rates.clone();
        if (wrenchRate == null || next == null || equalization == null) {
            return result;
        }
        double[] right = new double[6];
        double[] zeroNow = zeroTotal.values();
        double[] zeroLater = nextZero.values();
        for (int axis = 0; axis < 6; axis++) {
            // The fit delivers the required wrench less the zero-input wrench: both rates enter its own rate.
            right[axis] = (wrenchRate[axis] - (zeroLater[axis] - zeroNow[axis]) / 0.05) * weight(axis);
            for (int control = 0; control < columns.length; control++) {
                double columnRate = (nextColumns[control][axis] - columns[control][axis]) / 0.05;
                double offsetRate = (nextOffsets[control][axis] - offsets[control][axis]) / 0.05;
                right[axis] -= columnRate * fractions[control] + offsetRate
                    + columns[control][axis] * rates[control];
            }
        }
        double[][] normal = new double[6][6];
        double scale = 0;
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 6; column++) {
                for (double[] effect : columns) {
                    normal[row][column] += effect[row] * effect[column];
                }
            }
            scale = Math.max(scale, normal[row][row]);
        }
        for (int row = 0; row < 6; row++) {
            normal[row][row] += Math.max(scale, 1.0e-12) * 1.0e-9;
        }
        double[][] solved = TrimSolve.solve(normal, new double[][] {right});
        if (solved == null) {
            return result;
        }
        for (int control = 0; control < columns.length; control++) {
            for (int axis = 0; axis < 6; axis++) {
                result[control] += columns[control][axis] * solved[0][axis];
            }
        }
        return result;
    }

    /**
     * Spool equalization for the next {@link #begin}: control {@code i} is commanded
     * {@code x_i + gain_i (u_i - x_i)}, where {@code u_i} is its allocated fraction and {@code x_i} the fraction
     * its actuators currently deliver ({@code actuators}: each part's state when the command takes effect). A
     * first-order actuator chasing by {@code r_i} per tick then moves by {@code gain_i r_i} of the remaining
     * error; with {@code gain_i = r_s / r_i} every equalized control follows the same first-order response
     * {@code r_s}, so a change of the allocated wrench (feedback or feed-forward) is delivered along its own
     * direction rather than first by the fast actuators: differently spooling rotors do not turn a collective
     * change into a moment. The command lies between the delivered and the allocated fraction. Null disables it.
     */
    void equalize(double[] gains, List<double[]> actuators) {
        equalize(gains, actuators, null, null);
    }

    /**
     * Equalization plus the state drift of the actuators' delivered wrench: {@code next} is the forecast state one
     * tick later along the reference. At fixed actuator states the delivered fraction of a control changes with
     * the state (a propeller's thrust with its inflow), so following a fraction trajectory needs the actuator to
     * chase that drift too: the command is led by {@code -leadSeconds * d(delivered)/dt} as well.
     */
    void equalize(double[] gains, List<double[]> actuators, CraftModel.State next, double[] leadSeconds) {
        equalization = gains == null ? null : gains.clone();
        this.actuators = actuators;
        this.next = next;
        this.leadSeconds = leadSeconds == null ? null : leadSeconds.clone();
    }

    void preserveCoupledSeed(boolean value) {
        preserveCoupledSeed = value;
    }

    boolean feasibleSeed() {
        return feasibleSeed;
    }

    static long hullWork(CraftModel model) {
        var allocation = new Allocation(model);
        return model.parts().size() + model.points().size() + 1L
            + allocation.affected.stream().mapToLong(List::size).sum();
    }

    static long maximumWork(CraftModel model) {
        var allocation = new Allocation(model);
        long affected = allocation.affected.stream().mapToLong(List::size).sum();
        long count = model.points().size();
        return 409 * count + 233 * affected + 4L * model.parts().size()
            + (count + 1) * (3 * count + 2);
    }

    long evaluations() {
        return evaluations;
    }

    /** Cache propeller and passive-part wrenches; valid while state, environment and response stay fixed. */
    void cacheResponses(boolean enabled) {
        responseCache = enabled;
    }

    void momentTolerance(double value) {
        momentTolerance = value;
    }

    void begin(CraftModel.State state, CraftModel.Environment environment, double[] required,
               double length, int[] current, IntUnaryOperator constraint) {
        generation++;
        for (int control = 0; control < input.length; control++) {
            for (int level = 0; level < LEVELS; level++) {
                java.util.Arrays.fill(tables[control][level], 0);
                java.util.Arrays.fill(laterTables[control][level], 0);
            }
        }
        evaluations = 0;
        limited = false;
        java.util.Arrays.fill(quantization, 0);
        java.util.Arrays.fill(pointQuantum, 0);
        this.state = state;
        this.environment = environment;
        this.required = required.clone();
        this.length = length;
        source = current;
        this.constraint = constraint;
        total = CraftModel.Wrench.ZERO;
        copy = 0;
        initialize = 0;
        pass = 0;
        point = 0;
        stage = 0;
        preparation = bootstrap ? 0 : 7;
        actualEffect = CraftModel.Wrench.ZERO;
        nextEffect = CraftModel.Wrench.ZERO;
        warmRefinement = false;
        feasibleSeed = false;
        priorityFit = null;
        cursor = 0;
        affectedCursor = 0;
        iteration = 0;
        seedCost = Double.POSITIVE_INFINITY;
        zeroTotal = CraftModel.Wrench.ZERO;
        nextZero = CraftModel.Wrench.ZERO;
        seedTotal = CraftModel.Wrench.ZERO;
    }

    boolean done() {
        return stage == 5;
    }

    int input(int point) {
        return input[point];
    }

    private CraftModel.Wrench evaluate(int index) {
        return evaluate(index, input);
    }

    private double weight(int axis) {
        if ((freeAxes >> axis & 1) != 0) {
            return 0;
        }
        return axis >= 3 ? torqueWeight / length
            : axis == 0 || axis == 2 ? lateralWeight : 1;
    }

    private Cost score(CraftModel.Wrench wrench) {
        double[] actual = wrench.values();
        double result = 0;
        for (int axis = 0; axis < 6; axis++) {
            double delta = (actual[axis] - required[axis]) * weight(axis);
            result += delta * delta;
        }
        double moment = 0;
        for (int axis = 3; axis < 6; axis++) {
            if ((freeAxes >> axis & 1) == 0) {
                moment += Math.pow(actual[axis] - required[axis], 2);
            }
        }
        moment = Math.sqrt(moment);
        double support = 0;
        double speed = 0;
        if (priorityUp != null) {
            var force = wrench.force().subtract(new net.minecraft.world.phys.Vec3(required[0], required[1],
                required[2]));
            double quantum = Math.abs(priorityUp.x) * quantization[0]
                + Math.abs(priorityUp.y) * quantization[1] + Math.abs(priorityUp.z) * quantization[2];
            support = Math.max(0, -force.dot(priorityUp) - forceTolerance - quantum);
            speed = Math.pow(force.dot(priorityForward), 2);
            result -= speed;
        }
        double tolerance = Double.isNaN(momentTolerance) ? Math.sqrt(quantization[3] * quantization[3]
            + quantization[4] * quantization[4] + quantization[5] * quantization[5]) : momentTolerance;
        return new Cost(Math.max(0, moment - tolerance), support, result, speed);
    }

    private CraftModel.Wrench evaluate(int index, int[] values) {
        var part = model.parts().get(index);
        int key = -1;
        if (responseCache && (part instanceof CraftModel.Propeller
                || part instanceof CraftModel.Sail || part instanceof CraftModel.HullDrag)) {
            // A propeller reads exactly its own point; passive sails/hulls read none. State, environment
            // and response remain fixed throughout begin/step, so repeated passes have identical wrenches.
            key = part instanceof CraftModel.Propeller propeller && propeller.point() >= 0
                ? values[propeller.point()] : 0;
            int combinations = 16;
            if (propellerCache[index] == null) {
                propellerCache[index] = new CraftModel.Wrench[combinations];
                propellerGeneration[index] = new long[combinations];
            }
            if (propellerGeneration[index][key] == generation) {
                return propellerCache[index][key];
            }
        }
        double[] target = part.steadyTargets(values, state);
        double[] actual = response == null || response.get(index) == null ? target
            : part.advance(response.get(index), target, state);
        evaluations++;
        var result = part.wrench(state, actual, environment, 0.05 / environment.substeps());
        if (key >= 0) {
            propellerCache[index][key] = result;
            propellerGeneration[index][key] = generation;
        }
        return result;
    }

    /** Amortized continuous bootstrap, inverted through each point's nonlinear, measured-speed force curve. */
    private void prepare() {
        if (preparation == 0) {
            int fixed = constraint.applyAsInt(cursor);
            warm[cursor] = fixed < 0 ? source[cursor] : fixed;
            zero[cursor] = fixed < 0 ? 0 : fixed;
            fractions[cursor] = (freeAxes | pinnedAxes) != 0 && feedForward != null
                ? Math.clamp(feedForward[cursor], 0, 1) : 0;
            cursor++;
            if (cursor == input.length) {
                cursor = 0;
                preparation = 1;
            }
        } else if (preparation == 1) {
            zeroWrenches[cursor] = evaluate(cursor, zero);
            zeroTotal = zeroTotal.add(zeroWrenches[cursor]);
            if (next != null && equalization != null) {
                // The same part one tick later along the reference: what the actuators need not deliver changes
                // with the state too (a sail's or the hull's drag with the descent speed).
                var part = model.parts().get(cursor);
                double[] target = part.steadyTargets(zero, next);
                double[] held = response == null || response.get(cursor) == null ? target
                    : part.advance(response.get(cursor), target, next);
                nextZero = nextZero.add(part.wrench(next, held, environment, 0.05 / environment.substeps()));
                evaluations++;
            }
            cursor++;
            if (cursor == wrenches.length) {
                cursor = 0;
                double[] passive = zeroTotal.values();
                for (int axis = 0; axis < 6; axis++) {
                    if ((pinnedAxes >> axis & 1) != 0) {
                        required[axis] = passive[axis];
                    }
                }
                preparation = 2;
            }
        } else if (preparation == 2) {
            var parts = affected.get(cursor);
            if (affectedCursor < parts.size()) {
                int index = parts.get(affectedCursor++);
                int fixed = constraint.applyAsInt(cursor);
                var part = model.parts().get(index);
                double dt = 0.05 / environment.substeps();
                if (fixed < 0) {
                    // The exact one-tick wrench at every level; a fixed control has none to choose.
                    double[] none = zeroWrenches[index].values();
                    for (int level = 1; level < LEVELS; level++) {
                        zero[cursor] = level;
                        double[] changed = evaluate(index, zero).values();
                        for (int axis = 0; axis < 6; axis++) {
                            tables[cursor][level][axis] += changed[axis] - none[axis];
                        }
                    }
                    zero[cursor] = 0;
                }
                if (equalization != null) {
                    var delivered = part.wrench(state, actuators.get(index), environment, dt);
                    evaluations++;
                    actualEffect = actualEffect.add(new CraftModel.Wrench(
                        delivered.force().subtract(zeroWrenches[index].force()),
                        delivered.torque().subtract(zeroWrenches[index].torque())));
                    if (next != null) {
                        // Same actuator states, one tick later along the reference, against that state's own
                        // table (steady wrench at each level there).
                        zero[cursor] = fixed < 0 ? 0 : fixed;
                        var none = part.wrench(next, part.steadyTargets(zero, next), environment, dt);
                        var later = part.wrench(next, actuators.get(index), environment, dt);
                        evaluations += 2;
                        nextEffect = nextEffect.add(new CraftModel.Wrench(later.force().subtract(none.force()),
                            later.torque().subtract(none.torque())));
                        if (fixed < 0) {
                            double[] zeroValues = none.values();
                            for (int level = 1; level < LEVELS; level++) {
                                zero[cursor] = level;
                                double[] full = part.wrench(next, part.steadyTargets(zero, next), environment, dt)
                                    .values();
                                evaluations++;
                                for (int axis = 0; axis < 6; axis++) {
                                    laterTables[cursor][level][axis] += full[axis] - zeroValues[axis];
                                }
                            }
                            zero[cursor] = 0;
                        }
                    }
                }
            } else {
                double operating = Math.clamp(feedForward != null ? feedForward[cursor] : preferred[cursor], 0, 1);
                int[] window = window(tables[cursor], operating);
                double[] slope = secant(tables[cursor], window);
                double[] delivered = actualEffect.values();
                double[] later = nextEffect.values();
                boolean ahead = next != null && equalization != null;
                double[] laterSlope = ahead ? secant(laterTables[cursor], window) : slope;
                double dot = 0;
                double laterDot = 0;
                double laterNorm = 0;
                double norm = 0;
                for (int axis = 0; axis < 6; axis++) {
                    double w = weight(axis);
                    columns[cursor][axis] = slope[axis] * w;
                    // The line through the window's lower level.
                    offsets[cursor][axis] = (tables[cursor][window[0]][axis]
                        - slope[axis] * window[0] / (double) (LEVELS - 1)) * w;
                    double laterOffset = ahead ? laterTables[cursor][window[0]][axis]
                        - laterSlope[axis] * window[0] / (double) (LEVELS - 1) : w == 0 ? 0 : offsets[cursor][axis] / w;
                    nextColumns[cursor][axis] = laterSlope[axis] * w;
                    nextOffsets[cursor][axis] = laterOffset * w;
                    dot += (delivered[axis] * w - offsets[cursor][axis]) * columns[cursor][axis];
                    laterDot += (later[axis] - laterOffset) * laterSlope[axis] * w * w;
                    laterNorm += laterSlope[axis] * laterSlope[axis] * w * w;
                    norm += columns[cursor][axis] * columns[cursor][axis];
                }
                actual[cursor] = norm <= 1.0e-20 ? 0 : dot / norm;
                drift[cursor] = !ahead || norm <= 1.0e-20 || laterNorm <= 1.0e-20 ? 0
                    : (laterDot / laterNorm - actual[cursor]) / 0.05;
                nextEffect = CraftModel.Wrench.ZERO;
                cursor++;
                affectedCursor = 0;
                actualEffect = CraftModel.Wrench.ZERO;
                if (cursor == input.length) {
                    double[] baseline = zeroTotal.values();
                    for (int axis = 0; axis < 6; axis++) {
                        residual[axis] = (required[axis] - baseline[axis]) * weight(axis);
                        for (int control = 0; control < input.length; control++) {
                            residual[axis] -= offsets[control][axis] + columns[control][axis] * fractions[control];
                        }
                    }
                    cursor = 0;
                    preparation = 3;
                }
            }
        } else if (preparation == 3) {
            if (priorityUp != null) {
                if (priorityFit == null) {
                    // Warm start from the previous cycle's continuous command: the allocation stays continuous
                    // and among equivalent commands keeps the one the actuators already hold.
                    priorityFit = new PriorityFit(columns, residual, priorityUp, priorityForward,
                        feedForward == null ? preferred : feedForward, forceTolerance);
                } else if (priorityFit.step()) {
                    System.arraycopy(priorityFit.result(), 0, fractions, 0, fractions.length);
                    System.arraycopy(fractions, 0, preferred, 0, fractions.length);
                    double[] shortfall = new double[6];
                    if (priorityFit.bounded()) {
                        double[] free = priorityFit.unbounded();
                        for (int control = 0; control < fractions.length; control++) {
                            for (int axis = 0; axis < 6; axis++) {
                                shortfall[axis] += columns[control][axis] * (free[control] - fractions[control]);
                            }
                        }
                    }
                    // The same chain without the [0, 1] clamps: what the bounds cut from the lead.
                    double[] unclamped = fractions.clone();
                    if (rates != null) {
                        double[] lead = leadRates();
                        for (int control = 0; control < fractions.length; control++) {
                            unclamped[control] += lead[control] * leadTimes[control];
                            fractions[control] = Math.clamp(fractions[control] + lead[control] * leadTimes[control],
                                0, 1);
                        }
                    }
                    if (equalization != null) {
                        for (int control = 0; control < fractions.length; control++) {
                            if (leadSeconds != null) {
                                unclamped[control] -= leadSeconds[control] * drift[control];
                                fractions[control] = Math.clamp(fractions[control]
                                    - leadSeconds[control] * drift[control], 0, 1);
                            }
                            if (equalization[control] < 1) {
                                unclamped[control] = actual[control] + equalization[control]
                                    * (unclamped[control] - actual[control]);
                                fractions[control] = Math.clamp(actual[control] + equalization[control]
                                    * (fractions[control] - actual[control]), 0, 1);
                            }
                        }
                    }
                    double[] clipped = new double[6];
                    for (int control = 0; control < fractions.length; control++) {
                        for (int axis = 0; axis < 6; axis++) {
                            clipped[axis] += columns[control][axis] * (unclamped[control] - fractions[control]);
                        }
                    }
                    limited = exceeds(shortfall) || exceeds(clipped);
                    // The priority fit already handles unattainable commands simultaneously. Its best
                    // bounded command must not be replaced by single-coordinate refinement.
                    preserveCoupledSeed = true;
                    preparation = 4;
                    cursor = 0;
                }
                return;
            }
            double dot = 0;
            double norm = 0;
            for (int axis = 0; axis < 6; axis++) {
                dot += columns[cursor][axis] * residual[axis];
                norm += columns[cursor][axis] * columns[cursor][axis];
            }
            if (norm > 1.0e-12 && constraint.applyAsInt(cursor) < 0) {
                double next = Math.clamp(fractions[cursor] + dot / norm, 0, 1);
                for (int axis = 0; axis < 6; axis++) {
                    residual[axis] -= columns[cursor][axis] * (next - fractions[cursor]);
                }
                fractions[cursor] = next;
            }
            if (++cursor == input.length) {
                cursor = 0;
                if (++iteration == 160) {
                    double error = 0;
                    for (int control = 0; control < columns.length; control++) {
                        double projectionDot = 0;
                        double projectionNorm = 0;
                        for (int axis = 0; axis < 6; axis++) {
                            projectionDot += columns[control][axis] * residual[axis];
                            projectionNorm += columns[control][axis] * columns[control][axis];
                        }
                        if (projectionNorm > 1.0e-20) {
                            error = Math.max(error, Math.abs(projectionDot) / Math.sqrt(projectionNorm));
                        }
                    }
                    double weight = model.mass() * environment.gravity().apply(state.position()).length();
                    // Pose correction owns force perpendicular to the actuator span. It must not turn
                    // an otherwise feasible actuator command into the degraded saturated fallback.
                    feasibleSeed = error <= weight * Trim.ACCURACY;
                    preparation = 4;
                }
            }
        } else if (preparation == 4) {
            int fixed = constraint.applyAsInt(cursor);
            double fraction = Math.clamp(fractions[cursor] + ((feasibleSeed || preserveCoupledSeed)
                ? quantizationError[cursor] : 0), 0, 1);
            double norm = 0;
            for (int axis = 0; axis < 6; axis++) {
                norm += columns[cursor][axis] * columns[cursor][axis];
            }
            seedCost = Double.POSITIVE_INFINITY;
            for (int level = 0; level < LEVELS; level++) {
                double cost = 0;
                double dot = 0;
                for (int axis = 0; axis < 6; axis++) {
                    double value = tables[cursor][level][axis];
                    if (level > 0) {
                        pointQuantum[axis] = Math.max(pointQuantum[axis],
                            Math.abs(value - tables[cursor][level - 1][axis]));
                    }
                    // Against the fitted point on the control's local line.
                    double delta = value * weight(axis) - offsets[cursor][axis] - fraction * columns[cursor][axis];
                    cost += delta * delta;
                    dot += (value * weight(axis) - offsets[cursor][axis]) * columns[cursor][axis];
                }
                levelCosts[level] = cost;
                levelPositions[level] = norm <= 1.0e-20 ? 0 : dot / norm;
            }
            // Only the two adjacent levels that bracket the fitted point on the line may alternate (the highest such
            // pair, where a dead zone makes several levels equal). The actuator spools toward the average of what it
            // is commanded and its wrench is that of the averaged state: alternating levels further apart, across a
            // dead zone's corner, averages to a state deep in the dead zone that delivers none of the intended
            // wrench. Outside every bracket (beyond the table's ends) the closest level overall.
            int low = -1;
            for (int level = LEVELS - 2; level >= 0 && low < 0; level--) {
                double a = levelPositions[level];
                double b = levelPositions[level + 1];
                if (Math.min(a, b) <= fraction && fraction <= Math.max(a, b)) {
                    low = level;
                }
            }
            for (int level = low < 0 ? 0 : low; level < (low < 0 ? LEVELS : low + 2); level++) {
                if (levelCosts[level] < seedCost) {
                    seedCost = levelCosts[level];
                    seedBest = level;
                    seedBestFraction = levelPositions[level];
                }
            }
            for (int axis = 0; axis < 6; axis++) {
                // Half a simultaneous discrete-input cell is unavoidable quantization, not control reserve.
                quantization[axis] += pointQuantum[axis] / 2;
                pointQuantum[axis] = 0;
            }
            if ((feasibleSeed || preserveCoupledSeed) && fixed < 0 && fractions[cursor] > Trim.ACCURACY
                    && fractions[cursor] < 1 - Trim.ACCURACY) {
                quantizationError[cursor] += fractions[cursor] - seedBestFraction;
            } else {
                quantizationError[cursor] = 0;
            }
            seed[cursor++] = fixed < 0 ? seedBest : fixed;
            seedCost = Double.POSITIVE_INFINITY;
            if (cursor == input.length) {
                cursor = 0;
                preparation = 5;
            }
        } else if (preparation == 5) {
            seedTotal = seedTotal.add(evaluate(cursor++, seed));
            if (cursor == wrenches.length) {
                useSeed = true;
                cursor = 0;
                preparation = 6;
            }
        } else {
            input[cursor] = useSeed ? seed[cursor] : warm[cursor];
            if (++cursor == input.length) {
                copy = input.length;
                preparation = 7;
            }
        }
    }

    /**
     * True when the last allocation was cut by the actuator range: the bounded fit delivers a wrench other than
     * the same fit without bounds, or the spool lead and equalization were clamped, by more than the trim's
     * numerical accuracy (weight, weight times half diagonal). Integrators must not wind up against such a cut;
     * any other difference between required and delivered wrench is tracking error they are there to remove.
     */
    boolean limited() {
        return limited;
    }

    /** A weighted-column wrench difference beyond the numerical accuracy. */
    private boolean exceeds(double[] weighted) {
        double weight = model.mass() * environment.gravity().apply(state.position()).length();
        double force = 0;
        double torque = 0;
        for (int axis = 0; axis < 6; axis++) {
            if (weight(axis) == 0) {
                continue;
            }
            double value = weighted[axis] / weight(axis);
            if (axis < 3) {
                force += value * value;
            } else {
                torque += value * value;
            }
        }
        return Math.max(Math.sqrt(force) / weight, Math.sqrt(torque) / (weight * length)) > Trim.ACCURACY;
    }

    void step() {
        if (input.length == 0 && initialize == wrenches.length) {
            stage = 5;
            return;
        }
        if (input.length == 0) {
            preparation = 7;
        }
        if (preparation < 7) {
            prepare();
            return;
        }
        if (copy < input.length) {
            int fixed = constraint.applyAsInt(copy);
            input[copy] = fixed < 0 ? source[copy] : fixed;
            copy++;
            return;
        }
        if (initialize < wrenches.length) {
            wrenches[initialize] = evaluate(initialize);
            total = total.add(wrenches[initialize]);
            initialize++;
            return;
        }
        if (done()) {
            return;
        }
        if (feasibleSeed || preserveCoupledSeed) {
            // Preserve the globally fitted feasible command. Single-coordinate hard-priority moves can
            // strand coupled lift/moment axes; error diffusion realizes intermediate 0-15 inputs over time.
            stage = 5;
            return;
        }
        List<Integer> parts = affected.get(point);
        if (stage == 0) {
            baseline = total;
            part = 0;
            stage = 1;
            cost = null;
            best = input[point];
            value = 0;
        } else if (stage == 1) {
            if (part < parts.size()) {
                var wrench = wrenches[parts.get(part++)];
                baseline = new CraftModel.Wrench(baseline.force().subtract(wrench.force()),
                    baseline.torque().subtract(wrench.torque()));
            } else {
                stage = constraint.applyAsInt(point) < 0 ? 2 : 3;
                part = 0;
                candidate = baseline;
                total = baseline;
                if (stage == 2) {
                    input[point] = value;
                }
            }
        } else if (stage == 2) {
            if (part < parts.size()) {
                candidate = candidate.add(evaluate(parts.get(part++)));
            } else {
                Cost score = score(candidate);
                if (cost == null || score.compareTo(cost) < 0) {
                    cost = score;
                    best = value;
                }
                value++;
                if (value <= 15) {
                    part = 0;
                    candidate = baseline;
                    input[point] = value;
                } else {
                    stage = 3;
                    part = 0;
                    total = baseline;
                    input[point] = best;
                }
            }
        } else if (stage == 3) {
            if (part < parts.size()) {
                int index = parts.get(part++);
                wrenches[index] = evaluate(index);
                total = total.add(wrenches[index]);
            } else {
                point++;
                if (point == input.length) {
                    point = 0;
                    pass++;
                }
                if (pass < 6) {
                    stage = 0;
                } else if (!bootstrap) {
                    stage = 5;
                } else if (!warmRefinement) {
                    seedTotal = total;
                    cursor = 0;
                    copyingWarm = true;
                    stage = 4;
                } else if (score(seedTotal).compareTo(score(total)) < 0) {
                    cursor = 0;
                    copyingWarm = false;
                    stage = 4;
                } else {
                    stage = 5;
                }
            }
        } else if (stage == 4) {
            if (copyingWarm) {
                seed[cursor] = input[cursor];
                input[cursor] = warm[cursor];
            } else {
                input[cursor] = seed[cursor];
            }
            if (++cursor == input.length) {
                if (copyingWarm) {
                    warmRefinement = true;
                    initialize = 0;
                    total = CraftModel.Wrench.ZERO;
                    pass = 0;
                    point = 0;
                    stage = 0;
                } else {
                    stage = 5;
                }
            }
        }
    }
}
