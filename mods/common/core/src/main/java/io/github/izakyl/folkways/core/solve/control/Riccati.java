package io.github.izakyl.folkways.core.solve.control;

/** Discrete-time DARE: SDA cold start, Hewer policy iteration with a stabilizing neighbour. */
final class Riccati {
    /** Relative convergence tolerance for double-precision matrix iteration. */
    private static final double TOLERANCE = 1.0e-11;
    /** Numerical guard against non-convergent doubling or policy iterations. */
    private static final int ITERATIONS = 128;

    private Riccati() {
    }

    record Solution(double[][] p, double[][] k) {
    }

    static double[][] gain(double[][] a, double[][] b, double[][] r, double[][] p) {
        var work = new Gain(a, b, r, p);
        while (!work.step()) {
            // Small standalone callers own their budget.
        }
        return work.result();
    }

    private static final class Gain {
        private final double[][] a;
        private final double[][] b;
        private final double[][] r;
        private final double[][] p;
        private Linear.Product product;
        private Linear.Solve solve;
        private double[][] btP;
        private double[][] denominator;
        private double[][] numerator;
        private int stage;

        Gain(double[][] a, double[][] b, double[][] r, double[][] p) {
            this.a = a;
            this.b = b;
            this.r = r;
            this.p = p;
        }

        boolean step() {
            if (stage == 3) {
                if (solve == null) {
                    solve = new Linear.Solve(Linear.add(r, denominator), numerator);
                }
                return solve.step();
            }
            if (product == null) {
                product = switch (stage) {
                    case 0 -> new Linear.Product(Linear.transpose(b), p);
                    case 1 -> new Linear.Product(btP, b);
                    default -> new Linear.Product(btP, a);
                };
            }
            if (!product.step()) {
                return false;
            }
            switch (stage++) {
                case 0 -> btP = product.result();
                case 1 -> denominator = product.result();
                default -> numerator = product.result();
            }
            product = null;
            return false;
        }

        double[][] result() {
            return solve.result();
        }
    }

    static final class Synthesis {
        private final double[][] a;
        private final double[][] b;
        private final double[][] q;
        private final double[][] r;
        private double[][] doubled;
        private double[][] g;
        private double[][] h;
        private double[][] policy;
        private Stein stein;
        private int iteration;
        private Solution result;
        private String failure = "";
        private Linear.Product product;
        private Linear.Solve solve;
        private int stage;
        private double[][] gh;
        private double[][] inverse;
        private double[][] nextA;
        private double[][] nextH;
        private double[][] intermediate;
        private double[][] solvedG;
        private Linear.Solve initialSolve;
        private Linear.Product initialProduct;
        private double[][] finalP;
        private Linear.Cholesky cholesky;
        private Gain gain;
        private double[][] finalGain;
        private double[][] hewerClosed;
        private double[][] hewerCost;
        private int hewerStage;
        private int finalStage;


        Synthesis(double[][] a, double[][] b, double[][] q, double[][] r) {
            this(a, b, q, r, null);
        }

        Synthesis(double[][] a, double[][] b, double[][] q, double[][] r, double[][] neighbour) {
            this.a = Linear.copy(a);
            this.b = Linear.copy(b);
            this.q = Linear.copy(q);
            this.r = Linear.copy(r);
            doubled = this.a;
            h = this.q;
            initialSolve = new Linear.Solve(r, Linear.transpose(b));
            policy = neighbour == null ? null : Linear.copy(neighbour);
        }

        boolean step() {
            if (result != null || !failure.isEmpty()) {
                return true;
            }
            try {
                if (finalP != null) {
                    return finishStep();
                }
                if (g == null) {
                    if (initialProduct == null) {
                        if (!initialSolve.step()) {
                            return false;
                        }
                        initialProduct = new Linear.Product(b, initialSolve.result());
                    }
                    if (!initialProduct.step()) {
                        return false;
                    }
                    g = initialProduct.result();
                    initialProduct = null;
                    initialSolve = null;
                    return false;
                }
                if (policy != null) {
                    return hewer();
                }
                if (stage == 0 && product == null && ++iteration > ITERATIONS) {
                    failure = "riccati_unconverged";
                    return true;
                }
                if (stage == 1 || stage == 5) {
                    if (solve == null) {
                        solve = new Linear.Solve(Linear.add(Linear.identity(a.length), gh),
                            stage == 1 ? doubled : g);
                    }
                    if (!solve.step()) {
                        return false;
                    }
                    if (stage == 1) {
                        inverse = solve.result();
                    } else {
                        solvedG = solve.result();
                    }
                    solve = null;
                    stage++;
                    return false;
                }
                if (product == null) {
                    product = switch (stage) {
                        case 0 -> new Linear.Product(g, h);
                        case 2 -> new Linear.Product(doubled, inverse);
                        case 3 -> new Linear.Product(h, inverse);
                        case 4 -> new Linear.Product(Linear.transpose(doubled), intermediate);
                        case 6 -> new Linear.Product(doubled, solvedG);
                        default -> new Linear.Product(intermediate, Linear.transpose(doubled));
                    };
                }
                if (!product.step()) {
                    return false;
                }
                double[][] value = product.result();
                product = null;
                switch (stage++) {
                    case 0 -> gh = value;
                    case 2 -> nextA = value;
                    case 3, 6 -> intermediate = value;
                    case 4 -> nextH = Linear.symmetric(Linear.add(h, value));
                    case 7 -> {
                        double change = Linear.norm(Linear.add(nextH, h, -1));
                        h = nextH;
                        g = Linear.symmetric(Linear.add(g, value));
                        doubled = nextA;
                        stage = 0;
                        if (change <= TOLERANCE * Math.max(Double.MIN_NORMAL, Linear.norm(h))) {
                            finish(h);
                        }
                    }
                    default -> throw new IllegalStateException("Unexpected Riccati product");
                }
            } catch (IllegalArgumentException exception) {
                failure = "riccati_singular";
            }
            return result != null || !failure.isEmpty();
        }

        private boolean hewer() {
            if (stein == null && gain == null) {
                if (product == null) {
                    if (hewerStage == 0 && ++iteration > ITERATIONS) {
                        failure = "riccati_unconverged";
                        return true;
                    }
                    product = switch (hewerStage) {
                        case 0 -> new Linear.Product(b, policy);
                        case 1 -> new Linear.Product(r, policy);
                        default -> new Linear.Product(Linear.transpose(policy), hewerCost);
                    };
                }
                if (!product.step()) {
                    return false;
                }
                if (hewerStage == 0) {
                    hewerClosed = Linear.add(a, product.result(), -1);
                } else if (hewerStage == 1) {
                    hewerCost = product.result();
                } else {
                    stein = new Stein(hewerClosed, Linear.add(q, product.result()));
                }
                product = null;
                hewerStage = (hewerStage + 1) % 3;
                return false;
            }
            if (gain == null) {
                if (!stein.step()) {
                    return false;
                }
                if (stein.result() == null) {
                    failure = "riccati_unstable_neighbour";
                    return true;
                }
                gain = new Gain(a, b, r, stein.result());
            }
            if (!gain.step()) {
                return false;
            }
            double[][] p = stein.result();
            double[][] next = gain.result();
            double change = Linear.norm(Linear.add(next, policy, -1));
            policy = next;
            gain = null;
            stein = null;
            if (change <= TOLERANCE * Math.max(Double.MIN_NORMAL, Linear.norm(policy))) {
                finish(p);
            }
            return false;
        }

        private void finish(double[][] p) {
            finalP = p;
            cholesky = new Linear.Cholesky(p);
            gain = new Gain(a, b, r, p);
        }

        private boolean finishStep() {
            if (!cholesky.step()) {
                return false;
            }
            if (finalGain == null) {
                if (!gain.step()) {
                    return false;
                }
                finalGain = gain.result();
            }
            if (product == null) {
                product = switch (finalStage) {
                    case 0 -> new Linear.Product(b, finalGain);
                    case 1 -> new Linear.Product(finalP, hewerClosed);
                    default -> new Linear.Product(Linear.transpose(a), intermediate);
                };
            }
            if (!product.step()) {
                return false;
            }
            if (finalStage == 0) {
                hewerClosed = Linear.add(a, product.result(), -1);
            } else if (finalStage == 1) {
                intermediate = product.result();
            } else {
                double[][] right = Linear.add(q, product.result());
                double residual = Linear.norm(Linear.add(finalP, right, -1));
                if (residual > TOLERANCE * Math.max(Double.MIN_NORMAL, Linear.norm(finalP))) {
                    failure = "riccati_residual";
                } else {
                    result = new Solution(finalP, finalGain);
                }
            }
            finalStage++;
            product = null;
            return result != null || !failure.isEmpty();
        }

        Solution result() {
            return result;
        }

        String failure() {
            return failure;
        }
    }

    /** Smith doubling for P=C+A^T P A. An unstable policy cannot silently yield a certificate. */
    static final class Stein {
        private double[][] a;
        private double[][] p;
        private int iteration;
        private boolean done;
        private boolean failed;

        Stein(double[][] a, double[][] cost) {
            this.a = Linear.copy(a);
            p = Linear.copy(cost);
        }

        private Linear.Product product;
        private double[][] pa;
        private double[][] change;
        private int stage;

        boolean step() {
            if (done) {
                return true;
            }
            if (product == null) {
                product = switch (stage) {
                    case 0 -> new Linear.Product(p, a);
                    case 1 -> new Linear.Product(Linear.transpose(a), pa);
                    default -> new Linear.Product(a, a);
                };
            }
            if (!product.step()) {
                return false;
            }
            if (stage == 0) {
                pa = product.result();
                stage = 1;
            } else if (stage == 1) {
                change = product.result();
                stage = 2;
            } else {
                p = Linear.symmetric(Linear.add(p, change));
                a = product.result();
                stage = 0;
                if (!Double.isFinite(Linear.norm(p)) || ++iteration > ITERATIONS) {
                    failed = true;
                    done = true;
                } else if (Linear.norm(change)
                        <= TOLERANCE * Math.max(Double.MIN_NORMAL, Linear.norm(p))) {
                    done = true;
                }
            }
            product = null;
            return done;
        }

        double[][] result() {
            return done && !failed ? p : null;
        }
    }
}
