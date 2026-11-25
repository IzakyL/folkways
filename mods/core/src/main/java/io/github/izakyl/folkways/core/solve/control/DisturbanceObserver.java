package io.github.izakyl.folkways.core.solve.control;

import java.util.Arrays;

/** Offset-free predictor for a measured plant and a constant unknown wrench, synthesized by dual DARE. */
final class DisturbanceObserver {
    private final double[][] a;
    private final double[][] b;
    private final double[][] h;
    private final double[][] l;
    private final int physical;
    private double[] estimate;
    private double[] residual;

    DisturbanceObserver(double[][] a, double[][] b, double[][] h, double[][] l, int physical) {
        this.a = Linear.copy(a);
        this.b = Linear.copy(b);
        this.h = Linear.copy(h);
        this.l = Linear.copy(l);
        this.physical = physical;
        estimate = new double[a.length];
        residual = new double[h.length];
    }

    /** Measurement is at k; returned state and disturbance predict k+1 after the applied command. */
    double[] update(double[] measurement, double[] input) {
        if (measurement.length != h.length || input.length != b[0].length) {
            throw new IllegalArgumentException("Observer layout mismatch");
        }
        double[] expected = Linear.multiply(h, estimate);
        for (int row = 0; row < measurement.length; row++) {
            residual[row] = measurement[row] - expected[row];
        }
        double[] next = Linear.multiply(a, estimate);
        double[] command = Linear.multiply(b, input);
        double[] correction = Linear.multiply(l, residual);
        for (int row = 0; row < next.length; row++) {
            next[row] += command[row] + correction[row];
        }
        estimate = next;
        return next.clone();
    }

    double[][] gain() {
        return Linear.copy(l);
    }

    double[][] errorDynamics() {
        return Linear.add(a, Linear.multiply(l, h), -1);
    }

    double[] disturbance() {
        return Arrays.copyOfRange(estimate, physical, estimate.length);
    }

    double[] residual() {
        return residual.clone();
    }

    double[] state() {
        return estimate.clone();
    }

    void restore(double[] state) {
        if (state.length != estimate.length) {
            throw new IllegalArgumentException("Observer layout mismatch");
        }
        for (double value : state) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Non-finite observer state");
            }
        }
        estimate = state.clone();
    }

    /** All plant coordinates are measured; only the six constant wrench coordinates need an observer state. */
    static final class WrenchSynthesis {
        private final double[] processScale;
        private final double[] measurementScale;
        private final double[][] measured;
        private Linear.Product product;
        private Linear.Cholesky cholesky;
        private Linear.Solve solve;
        private Riccati.Synthesis riccati;
        private double[][] gram;
        private double[][] denominator;
        private double[][] gain;
        private int stage;
        private boolean failed;

        WrenchSynthesis(Layout layout, double[][] plant, double[][] injection, double[] process, double[] wrench,
                        double[] measurement, double responseTicks) {
            processScale = wrench.clone();
            measurementScale = new double[plant.length];
            int loads = injection[0].length;
            measured = new double[plant.length][loads];
            for (int row = 0; row < plant.length; row++) {
                double noise = process[row] + measurement[row];
                for (int column = 0; column < plant.length; column++) {
                    noise += Math.abs(plant[row][column]) * measurement[column];
                }
                measurementScale[row] = noise;
            }
            for (int axis = 0; axis < processScale.length; axis++) {
                double projection = 0;
                double norm = 0;
                for (int row : layout.responses()[axis]) {
                    projection += Math.abs(injection[row][axis]) * measurementScale[row];
                    norm += injection[row][axis] * injection[row][axis];
                }
                if (norm > 0) {
                    processScale[axis] = Math.max(processScale[axis], projection / norm / responseTicks);
                }
            }
            for (int row = 0; row < plant.length; row++) {
                for (int axis = 0; axis < loads; axis++) {
                    measured[row][axis] = injection[row][axis] * processScale[axis] / measurementScale[row];
                }
            }
        }

        boolean step() {
            if (gain != null || failed) {
                return true;
            }
            try {
                if (stage == 1) {
                    if (!cholesky.step()) {
                        return false;
                    }
                    // H^T H=L L^T compresses the whitened measurements without changing DARE.
                    riccati = new Riccati.Synthesis(Linear.identity(processScale.length),
                        cholesky.result(), Linear.identity(processScale.length),
                        Linear.identity(processScale.length));
                    stage = 2;
                    return false;
                }
                if (stage == 2) {
                    if (!riccati.step()) {
                        return false;
                    }
                    if (riccati.result() == null) {
                        failed = true;
                        return true;
                    }
                    stage = 3;
                    return false;
                }
                if (stage == 5) {
                    if (!solve.step()) {
                        return false;
                    }
                    var normalized = solve.result();
                    gain = new double[measured.length + processScale.length][measured.length];
                    for (int axis = 0; axis < processScale.length; axis++) {
                        for (int column = 0; column < measured.length; column++) {
                            gain[measured.length + axis][column] = normalized[axis][column]
                                * processScale[axis] / measurementScale[column];
                        }
                    }
                    return true;
                }
                if (product == null) {
                    product = switch (stage) {
                        case 0 -> new Linear.Product(Linear.transpose(measured), measured);
                        case 3 -> new Linear.Product(riccati.result().p(), gram);
                        default -> new Linear.Product(riccati.result().p(), Linear.transpose(measured));
                    };
                }
                if (!product.step()) {
                    return false;
                }
                if (stage == 0) {
                    gram = product.result();
                    cholesky = new Linear.Cholesky(gram);
                } else if (stage == 3) {
                    denominator = Linear.add(Linear.identity(processScale.length), product.result());
                } else {
                    solve = new Linear.Solve(denominator, product.result());
                }
                stage++;
                product = null;
            } catch (IllegalArgumentException exception) {
                failed = true;
            }
            return failed;
        }

        double[][] gain() {
            return gain;
        }
    }

    static final class Synthesis {
        private final double[][] a;
        private final double[][] b;
        private final double[][] h;
        private final int physical;
        private final double[] scales;
        private final double[] measurementScales;
        private Riccati.Synthesis riccati;
        private final double[][] normalizedA;
        private final double[][] normalizedB;
        private boolean coldRetry;

        Synthesis(double[][] plant, double[][] input, double[][] disturbance, double[][] measurement,
                  double[] processBounds, double[] wrenchBounds, double[] measurementBounds) {
            this(plant, input, disturbance, measurement, processBounds, wrenchBounds, measurementBounds, null);
        }

        Synthesis(double[][] plant, double[][] input, double[][] disturbance, double[][] measurement,
                  double[] processBounds, double[] wrenchBounds, double[] measurementBounds, double[][] previous) {
            physical = plant.length;
            int size = physical + disturbance[0].length;
            a = new double[size][size];
            b = new double[size][input[0].length];
            h = new double[measurement.length][size];
            for (int row = 0; row < physical; row++) {
                System.arraycopy(plant[row], 0, a[row], 0, physical);
                System.arraycopy(disturbance[row], 0, a[row], physical, size - physical);
                System.arraycopy(input[row], 0, b[row], 0, input[row].length);
            }
            for (int row = physical; row < size; row++) {
                a[row][row] = 1; // Unknown wrench is constant between process disturbances.
            }
            for (int row = 0; row < measurement.length; row++) {
                System.arraycopy(measurement[row], 0, h[row], 0, physical);
            }
            scales = new double[size];
            measurementScales = measurementBounds.clone();
            for (int row = 0; row < size; row++) {
                scales[row] = row < physical ? processBounds[row] : wrenchBounds[row - physical];
                if (!(scales[row] > 0)) {
                    throw new IllegalArgumentException("Observer process scale must be positive");
                }
            }
            double[][] normalized = new double[size][size];
            double[][] measured = new double[h.length][size];
            for (int row = 0; row < size; row++) {
                for (int column = 0; column < size; column++) {
                    normalized[row][column] = a[row][column] * scales[column] / scales[row];
                }
            }
            for (int row = 0; row < h.length; row++) {
                for (int column = 0; column < size; column++) {
                    measured[row][column] = h[row][column] * scales[column] / measurementScales[row];
                }
            }
            // This is a similarity/measurement-unit change; the physical covariance problem is unchanged.
            normalizedA = Linear.transpose(normalized);
            normalizedB = Linear.transpose(measured);
            double[][] seed = null;
            if (previous != null) {
                seed = new double[h.length][size];
                for (int row = 0; row < size; row++) {
                    for (int column = 0; column < h.length; column++) {
                        seed[column][row] = previous[row][column] * measurementScales[column] / scales[row];
                    }
                }
            }
            coldRetry = seed != null;
            riccati = new Riccati.Synthesis(normalizedA, normalizedB,
                Linear.identity(size), Linear.identity(h.length), seed);
        }

        private double[][] gain() {
            double[][] gain = Linear.transpose(riccati.result().k());
            for (int row = 0; row < gain.length; row++) {
                for (int column = 0; column < gain[row].length; column++) {
                    gain[row][column] *= scales[row] / measurementScales[column];
                }
            }
            return gain;
        }

        boolean step() {
            if (!riccati.step()) {
                return false;
            }
            if (riccati.result() == null && coldRetry) {
                coldRetry = false;
                riccati = new Riccati.Synthesis(normalizedA, normalizedB,
                    Linear.identity(a.length), Linear.identity(h.length));
                return false;
            }
            return true;
        }

        DisturbanceObserver result() {
            var solution = riccati.result();
            return solution == null ? null : new DisturbanceObserver(a, b, h,
                gain(), physical);
        }

        String failure() {
            return riccati.failure();
        }
    }
}
