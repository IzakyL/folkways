package io.github.izakyl.folkways.core.solve.control;

/**
 * One control's steady wrench as a smooth function of its command fraction, from the exact wrench at each of the 16
 * redstone levels.
 *
 * <p>The command a control receives is one of 16 levels; a fraction between two levels is realized by the
 * allocation's error diffusion, and the time average of alternating levels {@code k} and {@code k + 1} is the
 * chord between their wrenches. The exact continuous model is therefore the polyline through the 16 tabulated
 * wrenches. Whatever the parts do between levels does not matter: a propeller's dead zone (no thrust until its
 * slipstream outruns the axial inflow), the transmission's jump from 14/16 to full speed at level 15, and a
 * control driving several parts with different dead zones are all just values in the table.
 *
 * <p>The trim's KKT conditions contain the model's first derivative, and the planner differentiates the trim twice
 * along a route (attitude to angular acceleration), so the model must be C4 for a C3 trim. The polyline is
 * smoothed into the uniform quintic B-spline with the 16 levels as control points (fraction {@code u}, level
 * {@code t = 15 u}), with two linearly extrapolated phantom points at each end. The curve is C4, reproduces the
 * polyline wherever it is straight over the neighbouring levels, smooths a kink over about two levels either side
 * (at a dead zone's corner it lies {@code 28/120} of one level's thrust above the polyline), and never overshoots
 * it (variation diminishing): a monotone table stays monotone. Outside [0, 1] it continues linearly with its end
 * slope, so a Newton step that leaves the range stays well defined; range checks belong to the callers.
 *
 * <p>Values are normalized wrenches relative to the control at level 0, in the frame of the hull that built them.
 */
final class ControlCurve {
    static final int LEVELS = 16;
    private static final int LAST = LEVELS - 1;
    /** Phantom control points before level 0 (and after level 15). */
    private static final int PHANTOMS = 2;
    /** Uniform quintic B-spline basis on one segment, times 120: coefficients of s^0 .. s^5. */
    private static final double[][] BASIS = {{1, -5, 10, -10, 5, -1}, {26, -50, 20, 20, -20, 5},
        {66, 0, -60, 0, 30, -10}, {26, 50, 20, -20, -20, 10}, {1, 5, 10, 10, 5, -5}, {0, 0, 0, 0, 0, 1}};
    private static final double[][][] DERIVATIVES = derivatives();
    private static final double[] SCALES = {Math.pow(LAST, 0) / 120, Math.pow(LAST, 1) / 120,
        Math.pow(LAST, 2) / 120};
    /** Control points, index {@code k + PHANTOMS} for level {@code k}. */
    private final double[][] points;
    /** Smoothed values at the fixed search levels, built only for curves used by coordinate descent. */
    private volatile double[][] searchValues;

    /** {@code samples[k]}: the normalized wrench change from level 0 to level {@code k}; {@code samples[0]} is zero. */
    ControlCurve(double[][] samples) {
        if (samples.length != LEVELS) {
            throw new IllegalArgumentException("Expected one sample per input level");
        }
        points = new double[LEVELS + 2 * PHANTOMS][6];
        for (int level = 0; level < LEVELS; level++) {
            System.arraycopy(samples[level], 0, points[level + PHANTOMS], 0, 6);
        }
        double[] first = samples[0];
        double[] second = samples[1];
        double[] last = samples[LAST];
        double[] before = samples[LAST - 1];
        for (int phantom = 1; phantom <= PHANTOMS; phantom++) {
            for (int axis = 0; axis < 6; axis++) {
                points[PHANTOMS - phantom][axis] = first[axis] - phantom * (second[axis] - first[axis]);
                points[LAST + PHANTOMS + phantom][axis] = last[axis] + phantom * (last[axis] - before[axis]);
            }
        }
    }

    /** A control with no effect. */
    static ControlCurve none() {
        return new ControlCurve(new double[LEVELS][6]);
    }

    /** The exact wrench change at level {@code level} (the table, not the smoothed curve). */
    double[] level(int level) {
        return points[level + PHANTOMS].clone();
    }

    /** The full-range change, level 0 to level 15, from the table. */
    double[] chord() {
        return level(LAST);
    }

    double[] value(double fraction) {
        return evaluate(fraction, 0);
    }

    /** d(value)/d(fraction). */
    double[] slope(double fraction) {
        return evaluate(fraction, 1);
    }

    /** d2(value)/d(fraction)2; zero outside [0, 1]. */
    double[] curvature(double fraction) {
        return evaluate(fraction, 2);
    }

    private double[] evaluate(double fraction, int order) {
        double t = fraction * LAST;
        double[] result = new double[6];
        if (t < 0 || t > LAST) {
            // Linear continuation from the nearer end.
            boolean low = t < 0;
            double end = low ? 0 : LAST;
            double[] value = order == 2 ? new double[6] : evaluate(low ? 0 : 1, 0);
            double[] slope = evaluate(low ? 0 : 1, 1);
            if (order == 0) {
                for (int axis = 0; axis < 6; axis++) {
                    result[axis] = value[axis] + slope[axis] * (t - end) / LAST;
                }
                return result;
            }
            return order == 1 ? slope : result;
        }
        int segment = Math.min((int) Math.floor(t), LAST - 1);
        double s = t - segment;
        double scale = SCALES[order];
        // Segment j (levels j to j + 1) blends levels j - 2 .. j + 3, at indices j .. j + 5.
        for (int m = 0; m < 6; m++) {
            double weight = scale * polynomial(DERIVATIVES[order][m], s);
            double[] point = points[segment + m];
            for (int axis = 0; axis < 6; axis++) {
                result[axis] += weight * point[axis];
            }
        }
        return result;
    }

    /**
     * The fraction in [0, 1] whose wrench is closest to {@code target} (same frame and normalization): the best of
     * the 16 levels on the smoothed curve (the highest of equal ones), refined by projected Gauss-Newton steps with step
     * halving within the neighbouring levels.
     * Along a fixed direction the distance is unimodal for a monotone table, so this finds the global minimum.
     */
    double closest(double[] target, double seed) {
        double[][] candidates = searchValues;
        if (candidates == null) {
            candidates = new double[LEVELS][];
            for (int level = 0; level < LEVELS; level++) {
                candidates[level] = value(level / (double) LAST);
            }
            searchValues = candidates;
        }
        double best = Math.clamp(seed, 0, 1);
        double[] bestValue = value(best);
        double bestCost = distance(target, bestValue);
        for (int level = 0; level < LEVELS; level++) {
            double fraction = level / (double) LAST;
            double cost = distance(target, candidates[level]);
            // Ties go up: equal levels are a flat dead zone, and the target lies at its upper end.
            if (cost <= bestCost) {
                bestCost = cost;
                best = fraction;
                bestValue = candidates[level];
            }
        }
        double low = Math.max(0, best - 1.0 / LAST);
        double high = Math.min(1, best + 1.0 / LAST);
        for (int iteration = 0; iteration < 12; iteration++) {
            double[] value = bestValue;
            double[] slope = slope(best);
            double dot = 0;
            double norm = 0;
            for (int axis = 0; axis < 6; axis++) {
                dot += (target[axis] - value[axis]) * slope[axis];
                norm += slope[axis] * slope[axis];
            }
            if (norm <= 1.0e-24) {
                if (iteration == 0 && best + 0.5 / LAST <= high) {
                    // Flat at the start (inside a dead zone): begin half a level higher instead.
                    best += 0.5 / LAST;
                    bestValue = value(best);
                    bestCost = distance(target, bestValue);
                    continue;
                }
                break;
            }
            double step = dot / norm;
            double next = best;
            double cost = bestCost;
            double[] nextValue = bestValue;
            long evaluated = Double.doubleToRawLongBits(best);
            // Gauss-Newton with step halving: the curve bends within a level at a dead zone's corner.
            for (int halving = 0; halving < 30; halving++) {
                next = Math.clamp(best + step, low, high);
                long bits = Double.doubleToRawLongBits(next);
                // Clipping at a bound or rounding can repeat the exact same point through many halvings.
                if (bits != evaluated) {
                    nextValue = value(next);
                    cost = distance(target, nextValue);
                    evaluated = bits;
                }
                if (cost < bestCost) {
                    break;
                }
                step /= 2;
            }
            if (!(cost < bestCost)) {
                break;
            }
            boolean converged = Math.abs(next - best) <= 1.0e-13;
            best = next;
            bestCost = cost;
            bestValue = nextValue;
            if (converged) {
                break;
            }
        }
        return best;
    }

    /** Fixed polynomial derivatives; retain the original coefficient products and Horner operation order. */
    private static double[][][] derivatives() {
        double[][][] result = new double[3][BASIS.length][];
        for (int order = 0; order < result.length; order++) {
            for (int basis = 0; basis < BASIS.length; basis++) {
                double[] coefficients = new double[BASIS[basis].length - order];
                for (int power = order; power < BASIS[basis].length; power++) {
                    double factor = 1;
                    for (int k = 0; k < order; k++) {
                        factor *= power - k;
                    }
                    coefficients[power - order] = BASIS[basis][power] * factor;
                }
                result[order][basis] = coefficients;
            }
        }
        return result;
    }

    private static double polynomial(double[] coefficients, double s) {
        double result = 0;
        for (int power = coefficients.length - 1; power >= 0; power--) {
            result = result * s + coefficients[power];
        }
        return result;
    }

    private static double distance(double[] target, double[] value) {
        double result = 0;
        for (int axis = 0; axis < 6; axis++) {
            double delta = target[axis] - value[axis];
            result += delta * delta;
        }
        return result;
    }
}
