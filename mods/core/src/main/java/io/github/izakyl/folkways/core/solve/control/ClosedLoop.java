package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Frozen-parameter peak-to-peak certificates, with a geometric remainder and a slow-variation bound. */
final class ClosedLoop {
    /** Error diffusion's half-level carry, in fractions of the sixteen redstone levels. */
    static final double HALF_LEVEL = 1.0 / 30;

    private ClosedLoop() {
    }

    record Variant(double[][] a, double[][] b, double[][] k, double[][] e) {
        Variant(double[][] a, double[][] b, double[][] k) {
            this(a, b, k, null);
        }
    }

    record Certificate(double rho, double moment, double[] sigma, double[] delta) {
        double expansion(double eta) {
            return eta >= 0 && eta * moment < 1 ? 1 / (1 - eta * moment) : Double.POSITIVE_INFINITY;
        }

        double[] reserve(double eta) {
            double[] result = delta.clone();
            double expansion = expansion(eta);
            for (int input = 0; input < result.length; input++) {
                result[input] *= expansion;
            }
            return result;
        }
    }

    /** Synchronous entry point for small numerical fixtures; calibration retains Bounds across budget slices. */
    static Certificate certify(double[][] scale, double[][] gain, List<Variant> variants,
                               double[][] disturbance, double[] bounds, double[][] outputs) {
        var calculation = new Bounds(scale, gain, variants, disturbance, bounds, outputs);
        while (!calculation.step()) {
            // Small standalone callers own their work budget.
        }
        return calculation.result();
    }

    static final class OutputLimit extends IllegalArgumentException {
        OutputLimit(int output, double reached, double allowed) {
            super("Output " + output + " partial peak-to-peak sum " + reached + " exceeds " + allowed);
        }
    }

    static final class ReserveLimit extends IllegalArgumentException {
        ReserveLimit(int input, double reached) {
            super("Input " + input + " partial reserve " + reached + " requires at least half the fraction range");
        }
    }

    /** Propagate C*A^k by output rows; use logarithmically many full powers only to prove decay and the tail. */
    static final class Bounds {
        private final List<Variant> variants;
        private final double[][] disturbance;
        private final double[] bounds;
        private final double[][] noise;
        private final double[][] directions;
        private final double[][] sums;
        private final double[] scale;
        private final double[] sigma;
        private final double[] delta;
        private double[][] response;
        private double[][] nextResponse;
        private double[][] closed;
        private double[][] stability;
        private Linear.Product product;
        private int[][] noiseRows;
        private double[][] noiseValues;
        private int[][] initialRows;
        private int[][] closedColumns;
        private double[] limits;
        private int variant;
        private int row;
        private int tick;
        private int horizon;
        private int target;
        private int phase;
        private boolean stable;
        private double blockMass;
        private double blockMoment;
        private double infiniteMass;
        private double noiseNorm;
        private int constantFirst = -1;
        private int constantCount;
        private double[][] initial;
        private double[][] direct;
        private double[][] constantSum;
        private double[] constantPeak;
        private double[][] constantAxes;
        private Consumer<String> trace;
        private double constantNorm;
        private double initialNorm;
        private double rho;
        private double maximumMoment;
        private Certificate result;

        Bounds(double[][] weights, double[][] gain, List<Variant> variants,
               double[][] disturbance, double[] bounds, double[][] outputs) {
            if (variants.isEmpty()) {
                throw new IllegalArgumentException("No frozen parameter variants");
            }
            var unique = new ArrayList<Variant>();
            var buckets = new HashMap<Integer, List<Variant>>();
            for (var candidate : variants) {
                int hash = Objects.hash(Arrays.deepHashCode(candidate.a()), Arrays.deepHashCode(candidate.b()),
                    Arrays.deepHashCode(candidate.k()), Arrays.deepHashCode(candidate.e()));
                var bucket = buckets.computeIfAbsent(hash, ignored -> new ArrayList<>());
                boolean duplicate = false;
                for (var previous : bucket) {
                    duplicate |= Arrays.deepEquals(candidate.a(), previous.a())
                        && Arrays.deepEquals(candidate.b(), previous.b())
                        && Arrays.deepEquals(candidate.k(), previous.k())
                        && Arrays.deepEquals(candidate.e(), previous.e());
                }
                if (!duplicate) {
                    bucket.add(candidate);
                    unique.add(candidate);
                }
            }
            this.variants = List.copyOf(unique);
            this.disturbance = disturbance;
            this.bounds = bounds;
            scale = new double[weights.length];
            for (int state = 0; state < scale.length; state++) {
                scale[state] = 1 / Math.sqrt(weights[state][state]);
            }
            noise = new double[scale.length][bounds.length];
            directions = new double[outputs.length + gain.length][scale.length];
            for (int output = 0; output < directions.length; output++) {
                double[] direction = output < outputs.length ? outputs[output] : gain[output - outputs.length];
                for (int state = 0; state < scale.length; state++) {
                    directions[output][state] = direction[state] * scale[state];
                }
            }
            sigma = new double[outputs.length];
            delta = new double[gain.length];
            response = new double[directions.length][scale.length];
            nextResponse = new double[directions.length][scale.length];
            sums = new double[directions.length][bounds.length];
        }

        Bounds trace(Consumer<String> trace) {
            this.trace = trace;
            return this;
        }

        Bounds limits(double[] limits) {
            this.limits = limits;
            return this;
        }

        Bounds constant(int first, int count, double[][] initial, double[][] direct) {
            constantFirst = first;
            constantCount = count;
            this.initial = new double[scale.length][count];
            for (int state = 0; state < scale.length; state++) {
                for (int axis = 0; axis < count; axis++) {
                    this.initial[state][axis] = initial[state][axis] * bounds[first + axis] / scale[state];
                }
            }
            initialRows = new int[count][];
            for (int axis = 0; axis < count; axis++) {
                int entries = 0;
                for (double[] state : this.initial) {
                    entries += state[axis] != 0 ? 1 : 0;
                }
                initialRows[axis] = new int[entries];
                int cursor = 0;
                for (int state = 0; state < scale.length; state++) {
                    if (this.initial[state][axis] != 0) {
                        initialRows[axis][cursor++] = state;
                    }
                }
            }
            this.direct = direct;
            constantSum = new double[directions.length][count];
            constantPeak = new double[directions.length];
            constantAxes = new double[directions.length][count];
            return this;
        }

        boolean step() {
            // Numerical batching only: bound each work item by 32 output rows, independent of the plant size.
            for (int work = 0; work < 32; work++) {
                if (stepRow()) {
                    return true;
                }
            }
            return false;
        }

        private boolean stepRow() {
            if (result != null) {
                return true;
            }
            if (closed == null) {
                if (product == null) {
                    var value = variants.get(variant);
                    product = new Linear.Product(value.b(), value.k());
                }
                if (!product.step()) {
                    return false;
                }
                initialize(product.result());
                product = null;
                return false;
            }
            if (!stable) {
                return decayStep();
            }
            if (phase == 0) {
                double accumulated = 0;
                if (constantCount > 0) {
                    double peak = 0;
                    for (int axis = 0; axis < constantCount; axis++) {
                        double value = constantSum[row][axis];
                        for (int state : initialRows[axis]) {
                            value += response[row][state] * initial[state][axis];
                        }
                        peak += Math.abs(value);
                    }
                    if (trace != null && peak >= constantPeak[row]) {
                        for (int axis = 0; axis < constantCount; axis++) {
                            double value = constantSum[row][axis];
                            for (int state : initialRows[axis]) {
                                value += response[row][state] * initial[state][axis];
                            }
                            constantAxes[row][axis] = Math.abs(value);
                        }
                    }
                    constantPeak[row] = Math.max(constantPeak[row], peak);
                    accumulated += constantPeak[row];
                }
                for (int input = 0; input < bounds.length; input++) {
                    double value = 0;
                    int[] indices = noiseRows[input];
                    double[] entries = noiseValues[input];
                    for (int term = 0; term < indices.length; term++) {
                        value += response[row][indices[term]] * entries[term];
                    }
                    if (input >= constantFirst && input < constantFirst + constantCount) {
                        constantSum[row][input - constantFirst] += value;
                    } else {
                        sums[row][input] += Math.abs(value);
                        accumulated += sums[row][input];
                    }
                }
                if (trace == null && row >= sigma.length && accumulated >= 0.5) {
                    throw new ReserveLimit(row - sigma.length, accumulated);
                }
                if (trace == null && limits != null && row < limits.length && accumulated > limits[row]) {
                    throw new OutputLimit(row, accumulated, limits[row]);
                }
                if (++row == directions.length) {
                    row = 0;
                    phase = 1;
                }
                return false;
            }
            Arrays.fill(nextResponse[row], 0);
            for (int state = 0; state < scale.length; state++) {
                double value = response[row][state];
                if (value == 0) {
                    continue;
                }
                double[] operator = closed[state];
                for (int column : closedColumns[state]) {
                    nextResponse[row][column] += value * operator[column];
                }
            }
            if (++row < directions.length) {
                return false;
            }
            var previous = response;
            response = nextResponse;
            nextResponse = previous;
            tick++;
            if (tick == target) {
                boolean resolved = true;
                for (int output = 0; output < directions.length; output++) {
                    double size = rowNorm(directions[output]);
                    double sum = 0;
                    for (double value : sums[output]) {
                        sum += value;
                    }
                    resolved &= tail(output) <= Math.ulp((float) Math.max(size, sum));
                }
                if (resolved) {
                    finishVariant();
                    return result != null;
                }
                target *= 2;
                if (target > 65536) { // Numerical convergence guard, not a flight threshold.
                    throw new IllegalArgumentException("Peak-to-peak tail does not reach storage resolution");
                }
            }
            row = 0;
            phase = 0;
            return false;
        }

        private void initialize(double[][] feedback) {
            var value = variants.get(variant);
            closed = feedback;
            for (int i = 0; i < closed.length; i++) {
                for (int j = 0; j < closed.length; j++) {
                    closed[i][j] = (value.a()[i][j] - closed[i][j]) * scale[j] / scale[i];
                }
            }
            // Exact-zero sparsity only: retain every nonzero coefficient and the original summation order.
            closedColumns = new int[closed.length][];
            for (int state = 0; state < closed.length; state++) {
                int count = 0;
                for (double entry : closed[state]) {
                    count += entry != 0 ? 1 : 0;
                }
                closedColumns[state] = new int[count];
                int cursor = 0;
                for (int column = 0; column < closed.length; column++) {
                    if (closed[state][column] != 0) {
                        closedColumns[state][cursor++] = column;
                    }
                }
            }
            var injection = value.e() == null ? disturbance : value.e();
            noiseNorm = 0;
            constantNorm = 0;
            initialNorm = 0;
            for (int state = 0; state < noise.length; state++) {
                for (int input = 0; input < bounds.length; input++) {
                    if (!(bounds[input] >= 0) || !Double.isFinite(bounds[input])) {
                        throw new IllegalArgumentException("Invalid disturbance bound");
                    }
                    noise[state][input] = injection[state][input] * bounds[input] / scale[state];
                }
                double ordinary = 0;
                double constant = 0;
                for (int input = 0; input < bounds.length; input++) {
                    if (input >= constantFirst && input < constantFirst + constantCount) {
                        constant += Math.abs(noise[state][input]);
                    } else {
                        ordinary += Math.abs(noise[state][input]);
                    }
                }
                noiseNorm = Math.max(noiseNorm, ordinary);
                constantNorm = Math.max(constantNorm, constant);
                if (constantCount > 0) {
                    initialNorm = Math.max(initialNorm, rowNorm(initial[state]));
                }
            }
            noiseRows = new int[bounds.length][];
            noiseValues = new double[bounds.length][];
            for (int input = 0; input < bounds.length; input++) {
                int count = 0;
                for (double[] entries : noise) {
                    count += entries[input] != 0 ? 1 : 0;
                }
                noiseRows[input] = new int[count];
                noiseValues[input] = new double[count];
                int cursor = 0;
                for (int state = 0; state < noise.length; state++) {
                    if (noise[state][input] != 0) {
                        noiseRows[input][cursor] = state;
                        noiseValues[input][cursor++] = noise[state][input];
                    }
                }
            }
            for (int output = 0; output < directions.length; output++) {
                System.arraycopy(directions[output], 0, response[output], 0, scale.length);
                Arrays.fill(sums[output], 0);
                if (constantCount > 0) {
                    constantPeak[output] = 0;
                    for (int axis = 0; axis < constantCount; axis++) {
                        constantSum[output][axis] = direct[output][axis] * bounds[constantFirst + axis];
                    }
                }
            }
            stability = closed;
            horizon = 1;
            blockMass = 1;
            blockMoment = 1;
            stable = false;
            row = 0;
            tick = 0;
            phase = 0;
        }

        private boolean decayStep() {
            if (product == null) {
                product = new Linear.Product(stability, stability);
            }
            if (!product.step()) {
                return false;
            }
            double previousNorm = Linear.norm(stability);
            // Binary blocks: S(2h)<=S(h)*(1+||A^h||); include the h offset for the first moment.
            blockMoment = blockMoment * (1 + previousNorm) + horizon * previousNorm * blockMass;
            blockMass *= 1 + previousNorm;
            stability = product.result();
            product = null;
            horizon *= 2;
            double norm = Linear.norm(stability);
            if (!Double.isFinite(norm) || !Double.isFinite(blockMoment) || horizon > 65536) {
                throw new IllegalArgumentException("Frozen variant " + variant + " norm=" + norm
                    + " horizon=" + horizon + " does not decay at quantization resolution");
            }
            if (norm <= Math.ulp(1.0f)) {
                stable = true;
                target = horizon;
                rho = Math.max(rho, Math.pow(norm, 1.0 / horizon));
                infiniteMass = blockMass / (1 - norm);
                double moment = blockMoment / (1 - norm)
                    + horizon * blockMass * norm / ((1 - norm) * (1 - norm));
                maximumMoment = Math.max(maximumMoment, moment);
            }
            return false;
        }

        private double tail(int output) {
            return rowNorm(response[output]) * infiniteMass * (noiseNorm + constantNorm + initialNorm);
        }

        private void finishVariant() {
            for (int output = 0; output < directions.length; output++) {
                double remaining = rowNorm(response[output]) * infiniteMass;
                double total = remaining * noiseNorm;
                if (constantCount > 0) {
                    total += Math.max(constantPeak[output], rowNorm(constantSum[output])
                        + remaining * (constantNorm + initialNorm));
                }
                for (double entry : sums[output]) {
                    total += entry;
                }
                if (output < sigma.length) {
                    sigma[output] = Math.max(sigma[output], total);
                } else {
                    int input = output - sigma.length;
                    // C includes the previous carry: this bounds the argument of nearest-level rounding.
                    // An argument in [0,1] rounds to a legal level and leaves |carry_next| <= 1/30.
                    delta[input] = Math.max(delta[input], total);
                    if (trace != null) {
                        trace.accept("variant=" + variant + " input=" + input + " columns="
                            + Arrays.toString(sums[output]) + " constant=" + Arrays.toString(constantAxes[output])
                            + " tail=" + (total - constantPeak[output] - Arrays.stream(sums[output]).sum())
                            + " total=" + total);
                    }
                }
            }
            closed = null;
            if (++variant == variants.size()) {
                double low = Double.POSITIVE_INFINITY;
                double high = 0;
                for (double value : scale) {
                    low = Math.min(low, value);
                    high = Math.max(high, value);
                }
                result = new Certificate(rho, maximumMoment * high / low, sigma, delta);
            }
        }

        Certificate result() {
            if (result == null) {
                throw new IllegalStateException("Unfinished peak-to-peak bound");
            }
            return result;
        }
    }

    private static double rowNorm(double[] row) {
        double norm = 0;
        for (double value : row) {
            norm += Math.abs(value);
        }
        return norm;
    }
}
