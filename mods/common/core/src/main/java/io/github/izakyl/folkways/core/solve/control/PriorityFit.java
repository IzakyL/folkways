package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Bounded prioritized allocation: moments, a primary force axis, then the remaining forces together.
 * Hover aircraft prioritize support; runway aircraft prioritize thrust to retain wing lift.
 *
 * <p>A primal active-set method on the box {@code 0 <= x <= 1}. On the current free set it takes the smallest
 * change from the preferred command (normally the previous cycle's command) that meets the wrench rows level
 * by level; a lower level only moves the controls along directions that leave the higher levels' achieved
 * values in place. The step stops at the first bound it meets and fixes that coordinate. Once a free-set
 * optimum is reached, a fixed coordinate whose multiplier says it should move back inside is released again,
 * so a bound met on the way does not strand the final command.
 *
 * <p>Each row has a tolerance: an error it accepts rather than spend a full actuator range on it, ten times
 * more per lower level. The tolerance damps a row with almost no authority, and keeps such a row from claiming
 * the authority of a lower row nearly parallel to it. Side force and thrust share a level because a slight
 * yaw makes the side row a tiny multiple of the thrust row: ranked above thrust, a negligible side force would
 * set the thrust and drive the propellers to a bound.
 */
final class PriorityFit {
    /** Moments, the primary force axis, then the remaining force plane. */
    private static final int[][] LEVELS = {{0, 1, 2}, {3}, {4, 5}};
    private final int[][] levels;
    private static final double LEVEL_TOLERANCE = 10;
    private static final double RELEASE = 1.0e-9;
    private final double[][] columns;
    private final double[][] source;
    private final Vec3 up;
    private final Vec3 forward;
    private final double[] target;
    private final double[] damping = new double[6];
    private final double[] preferred;
    private final double[] fractions;
    private final int[] bound;
    private final boolean[] released;
    private final double[][] gram = new double[6][6];
    private final double[] residual = new double[6];
    private final double[] dual = new double[6];
    private final double[] delta;
    private final int limit;
    private int iterations;
    private int stage = -1;
    private int cursor;
    private int blocking = -1;
    private int release = -1;
    private double releaseViolation;
    private double step = 1;
    private boolean done;

    PriorityFit(double[][] source, double[] required, Vec3 up, Vec3 forward) {
        this(source, required, up, forward, new double[source.length], 0);
    }

    /**
     * @param preferred the command to stay closest to, normally the previous cycle's
     * @param tolerance the moment rows' acceptable error in weighted wrench units; zero solves exactly
     */
    PriorityFit(double[][] source, double[] required, Vec3 up, Vec3 forward, double[] preferred,
                        double tolerance) {
        this(source, required, up, forward, preferred, tolerance, LEVELS);
    }

    /** Ground allocation ranks forward force before yaw; the airborne ordering remains the default. */
    PriorityFit(double[][] source, double[] required, Vec3 up, Vec3 forward, double[] preferred,
                        double tolerance, int[][] levels) {
        this.levels = levels;
        this.source = source;
        this.up = up;
        this.forward = forward;
        columns = new double[source.length][6];
        this.preferred = new double[source.length];
        fractions = new double[source.length];
        bound = new int[source.length];
        released = new boolean[source.length];
        delta = new double[source.length];
        for (int control = 0; control < source.length; control++) {
            this.preferred[control] = Mth.clamp(preferred[control], 0, 1);
            fractions[control] = this.preferred[control];
        }
        for (int level = 0; level < levels.length; level++) {
            for (int axis : levels[level]) {
                damping[axis] = Math.pow(tolerance * Math.pow(LEVEL_TOLERANCE, level), 2);
            }
        }
        target = transform(required, up, forward);
        // Each solve fixes or releases one coordinate; the cycle's work bound allows controlCount + 1 solves.
        limit = source.length + 1;
    }

    private static double[] transform(double[] value, Vec3 up, Vec3 forward) {
        Vec3 force = new Vec3(value[0], value[1], value[2]);
        Vec3 side = up.cross(forward).normalize();
        return new double[] {value[3], value[4], value[5], force.dot(up), force.dot(side), force.dot(forward)};
    }

    boolean step() {
        if (done || columns.length == 0) {
            done = true;
            return true;
        }
        if (stage == -1) {
            columns[cursor] = transform(source[cursor], up, forward);
            if (++cursor == columns.length) {
                cursor = 0;
                stage = 0;
                begin();
            }
        } else if (stage == 0) {
            // Free coordinates enter around the preferred command, fixed ones at their bound.
            double[] column = columns[cursor];
            boolean free = bound[cursor] == 0;
            double value = free ? preferred[cursor] : fractions[cursor];
            for (int row = 0; row < 6; row++) {
                residual[row] -= column[row] * value;
                if (free) {
                    for (int axis = 0; axis < 6; axis++) {
                        gram[row][axis] += column[row] * column[axis];
                    }
                }
            }
            if (++cursor == columns.length) {
                stage = 1;
                cursor = 0;
            }
        } else if (stage == 1) {
            solve();
            stage = 2;
        } else if (stage == 2) {
            // From the current command toward the free-set optimum, as far as the box allows.
            delta[cursor] = bound[cursor] != 0 ? 0
                : preferred[cursor] + dot(columns[cursor], dual) - fractions[cursor];
            double available = delta[cursor] > 0 ? (1 - fractions[cursor]) / delta[cursor]
                : delta[cursor] < 0 ? -fractions[cursor] / delta[cursor] : Double.POSITIVE_INFINITY;
            if (available < step) {
                step = Math.max(0, available);
                blocking = cursor;
            }
            if (++cursor == columns.length) {
                cursor = 0;
                stage = 3;
            }
        } else {
            fractions[cursor] = Mth.clamp(fractions[cursor] + step * delta[cursor], 0, 1);
            if (blocking < 0 && bound[cursor] != 0 && !released[cursor]) {
                // At the free-set optimum the dual prices each row. A fixed coordinate whose priced gradient
                // points into the box is held only by a bound met on the way there.
                double violation = (dot(columns[cursor], dual) - (fractions[cursor] - preferred[cursor]))
                    * bound[cursor];
                if (violation < -RELEASE && violation < releaseViolation) {
                    releaseViolation = violation;
                    release = cursor;
                }
            }
            if (++cursor == columns.length) {
                if (blocking >= 0) {
                    bound[blocking] = delta[blocking] > 0 ? 1 : -1;
                    fractions[blocking] = delta[blocking] > 0 ? 1 : 0;
                } else if (release >= 0) {
                    // Released once per fit: the active set cannot cycle within the work bound.
                    bound[release] = 0;
                    released[release] = true;
                } else {
                    done = true;
                    return true;
                }
                if (++iterations >= limit) {
                    done = true;
                    return true;
                }
                cursor = 0;
                stage = 0;
                begin();
            }
        }
        return done;
    }

    private void begin() {
        blocking = -1;
        release = -1;
        releaseViolation = 0;
        step = 1;
        System.arraycopy(target, 0, residual, 0, 6);
        for (var row : gram) {
            java.util.Arrays.fill(row, 0);
        }
    }

    /**
     * Priority levels in order, each solved within what the higher levels leave free: the rows of a level by
     * damped least squares together, then projected out of the lower levels. With a tolerance, a level is
     * projected out only as far as its authority exceeds that tolerance. Without one, rows without authority
     * are skipped and the rows of a level are met in order.
     */
    private void solve() {
        java.util.Arrays.fill(dual, 0);
        double[][] basis = new double[6][6];
        double scale = 0;
        for (int axis = 0; axis < 6; axis++) {
            scale = Math.max(scale, gram[axis][axis]);
        }
        double[][][] factors = new double[levels.length][][];
        double[] product = new double[3];
        for (int level = 0; level < levels.length; level++) {
            int[] rows = levels[level];
            for (int row : rows) {
                java.util.Arrays.fill(basis[row], 0);
                basis[row][row] = 1;
            }
            // Reorthogonalize against the higher levels; constant work independent of aircraft size.
            for (int pass = 0; pass < 2; pass++) {
                for (int previous = 0; previous < level; previous++) {
                    int[] higher = levels[previous];
                    for (int row : rows) {
                        for (int index = 0; index < higher.length; index++) {
                            product[index] = product(basis[row], basis[higher[index]]);
                        }
                        double[] coefficient = solve(factors[previous], product, higher.length);
                        for (int index = 0; index < higher.length; index++) {
                            for (int component = 0; component < 6; component++) {
                                basis[row][component] -= coefficient[index] * basis[higher[index]][component];
                            }
                        }
                    }
                }
            }
            double[][] matrix = new double[rows.length][rows.length];
            for (int first = 0; first < rows.length; first++) {
                for (int second = 0; second < rows.length; second++) {
                    matrix[first][second] = product(basis[rows[first]], basis[rows[second]])
                        + (first == second ? damping[rows[first]] : 0);
                }
                product[first] = residual[rows[first]] - dot(gram[rows[first]], dual);
            }
            factors[level] = factor(matrix, scale * 1.0e-12);
            double[] amount = solve(factors[level], product, rows.length);
            for (int index = 0; index < rows.length; index++) {
                for (int component = 0; component < 6; component++) {
                    dual[component] += amount[index] * basis[rows[index]][component];
                }
            }
        }
    }

    /** LDLᵀ in place (D on the diagonal); a pivot without authority is dropped, solving in row order. */
    private static double[][] factor(double[][] matrix, double threshold) {
        int size = matrix.length;
        for (int column = 0; column < size; column++) {
            double pivot = matrix[column][column];
            for (int previous = 0; previous < column; previous++) {
                pivot -= matrix[column][previous] * matrix[column][previous] * matrix[previous][previous];
            }
            matrix[column][column] = pivot <= threshold ? 0 : pivot;
            for (int row = column + 1; row < size; row++) {
                double value = matrix[row][column];
                for (int previous = 0; previous < column; previous++) {
                    value -= matrix[row][previous] * matrix[column][previous] * matrix[previous][previous];
                }
                matrix[row][column] = matrix[column][column] == 0 ? 0 : value / matrix[column][column];
            }
        }
        return matrix;
    }

    private static double[] solve(double[][] factor, double[] right, int size) {
        double[] result = new double[size];
        for (int row = 0; row < size; row++) {
            result[row] = right[row];
            for (int previous = 0; previous < row; previous++) {
                result[row] -= factor[row][previous] * result[previous];
            }
        }
        for (int row = 0; row < size; row++) {
            result[row] = factor[row][row] == 0 ? 0 : result[row] / factor[row][row];
        }
        for (int row = size - 1; row >= 0; row--) {
            for (int next = row + 1; next < size; next++) {
                result[row] -= factor[next][row] * result[next];
            }
        }
        return result;
    }

    private double product(double[] first, double[] second) {
        double result = 0;
        for (int row = 0; row < 6; row++) {
            result += first[row] * dot(gram[row], second);
        }
        return result;
    }

    private static double dot(double[] first, double[] second) {
        double result = 0;
        for (int axis = 0; axis < 6; axis++) {
            result += first[axis] * second[axis];
        }
        return result;
    }

    /** True once the fit ended with a coordinate held at a bound. */
    boolean bounded() {
        for (int value : bound) {
            if (value != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * The same prioritized fit without the box: every coordinate free, one solve around the preferred command.
     * Compared with {@link #result()} it isolates what the [0, 1] bounds took from the wrench.
     */
    double[] unbounded() {
        if (!done) {
            throw new IllegalStateException("Priority allocation is incomplete");
        }
        begin();
        for (int control = 0; control < columns.length; control++) {
            double[] column = columns[control];
            for (int row = 0; row < 6; row++) {
                residual[row] -= column[row] * preferred[control];
                for (int axis = 0; axis < 6; axis++) {
                    gram[row][axis] += column[row] * column[axis];
                }
            }
        }
        solve();
        double[] result = new double[columns.length];
        for (int control = 0; control < columns.length; control++) {
            result[control] = preferred[control] + dot(columns[control], dual);
        }
        return result;
    }

    double[] result() {
        if (!done) {
            throw new IllegalStateException("Priority allocation is incomplete");
        }
        return fractions.clone();
    }
}
