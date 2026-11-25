package io.github.izakyl.folkways.core.solve.control;

/** Steady regulator equations: hold position and heading while allowing the required trim attitude to change. */
final class OffsetFree {
    private OffsetFree() {
    }

    record Solution(double[][] state, double[][] input, double[][] feedForward) {
    }

    static final class Synthesis {
        private final double[][] equations;
        private final double[][] right;
        private final double[] scale;
        private final double[][] gain;
        private final int states;
        private Linear.Product product;
        private Linear.Solve solve;
        private double[][] regulator;
        private Solution result;
        private int stage;

        Synthesis(Plant plant, Layout layout, double[][] gain, double[] allowed, double[] fractions) {
            states = plant.a().length;
            this.gain = gain;
            int inputs = fractions.length;
            int references = layout.references().length;
            equations = new double[states + references][states + inputs];
            right = new double[states + references][plant.disturbances()];
            scale = new double[states + inputs];
            System.arraycopy(allowed, 0, scale, 0, states);
            for (int input = 0; input < inputs; input++) {
                scale[states + input] = Math.min(fractions[input], 1 - fractions[input]);
            }
            for (int row = 0; row < states; row++) {
                for (int column = 0; column < states; column++) {
                    equations[row][column] = ((row == column ? 1 : 0) - plant.a()[row][column]) * scale[column];
                }
                for (int input = 0; input < inputs; input++) {
                    equations[row][states + input] = -plant.b()[row][input] * scale[states + input];
                }
                System.arraycopy(plant.e()[row], 0, right[row], 0, plant.disturbances());
            }
            for (int reference = 0; reference < references; reference++) {
                int state = layout.references()[reference];
                equations[states + reference][state] = scale[state];
            }
        }

        boolean step() {
            if (result != null) {
                return true;
            }
            if (stage == 1) {
                if (!solve.step()) {
                    return false;
                }
                stage = 2;
                return false;
            }
            if (product == null) {
                product = switch (stage) {
                    case 0 -> new Linear.Product(equations, Linear.transpose(equations));
                    case 2 -> new Linear.Product(Linear.transpose(equations), solve.result());
                    default -> new Linear.Product(equations, regulator);
                };
            }
            if (!product.step()) {
                return false;
            }
            if (stage == 0) {
                solve = new Linear.Solve(product.result(), right);
            } else if (stage == 2) {
                regulator = product.result();
            } else {
                double error = Linear.norm(Linear.add(product.result(), right, -1));
                if (error > Math.sqrt(Math.ulp(1.0)) * Math.max(Double.MIN_NORMAL, Linear.norm(right))) {
                    throw new IllegalArgumentException("Constant wrench cannot be balanced at zero reference error");
                }
                double[][] state = new double[states][right[0].length];
                double[][] input = new double[gain.length][right[0].length];
                double[][] feedForward = new double[gain.length][right[0].length];
                for (int row = 0; row < regulator.length; row++) {
                    for (int column = 0; column < right[0].length; column++) {
                        if (row < states) {
                            state[row][column] = scale[row] * regulator[row][column];
                        } else {
                            input[row - states][column] = scale[row] * regulator[row][column];
                            feedForward[row - states][column] = input[row - states][column];
                            for (int physical = 0; physical < states; physical++) {
                                feedForward[row - states][column] += gain[row - states][physical]
                                    * state[physical][column];
                            }
                        }
                    }
                }
                result = new Solution(state, input, feedForward);
                return true;
            }
            product = null;
            stage++;
            return false;
        }

        Solution result() {
            if (result == null) {
                throw new IllegalStateException("Unfinished offset-free regulator");
            }
            return result;
        }
    }
}
