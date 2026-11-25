package io.github.izakyl.folkways.core.solve.control;

/** Measured-state feedback and a residual wrench observer, preserving shared impulses in their l1 certificate. */
final class JointLoop {
    private JointLoop() {
    }

    static double[][] gain(double[][] k, double[][] f) {
        int states = k[0].length;
        int loads = f[0].length;
        double[][] result = new double[k.length][states + loads + k.length];
        for (int input = 0; input < k.length; input++) {
            System.arraycopy(k[input], 0, result[input], 0, states);
            System.arraycopy(f[input], 0, result[input], states, loads);
        }
        return result;
    }

    /** Negative command before rounding, including the previous diffusion carry. */
    static double[][] controlGain(double[][] k, double[][] f) {
        double[][] result = gain(k, f);
        int carry = k[0].length + f[0].length;
        for (int input = 0; input < k.length; input++) {
            result[input][carry + input] = -1;
        }
        return result;
    }

    static double[][] initial(int physical, int states, int loads) {
        double[][] result = new double[states][loads];
        for (int axis = 0; axis < loads; axis++) {
            result[physical + axis][axis] = 1;
        }
        return result;
    }

    static double[][] direct(int outputs, double[][] f) {
        int loads = f[0].length;
        double[][] result = new double[outputs + f.length][loads];
        for (int input = 0; input < f.length; input++) {
            for (int axis = 0; axis < loads; axis++) {
                result[outputs + input][axis] = -f[input][axis];
            }
        }
        return result;
    }

    static final class Synthesis {
        private final Plant nominal;
        private final ClosedLoop.Variant plant;
        private final double[][] l;
        private final double[][] f;
        private final double[][] a;
        private final double[][] b;
        private final double[][] e;
        private final int states;
        private final int inputs;
        private final int loads;
        private int row;

        Synthesis(Plant nominal, ClosedLoop.Variant plant, double[][] l, double[][] f) {
            this.nominal = nominal;
            this.plant = plant;
            this.l = l;
            this.f = f;
            states = nominal.a().length;
            inputs = plant.b()[0].length;
            loads = nominal.disturbances();
            int size = states + loads + inputs;
            a = new double[size][size];
            b = new double[size][inputs];
            // Process, current/next measurement, constant load, load increment/initial error, quantizer carry.
            e = new double[size][3 * states + 2 * loads + inputs];
        }

        boolean step() {
            if (row == a.length) {
                return true;
            }
            int disturbance = 3 * states;
            int increments = disturbance + loads;
            int quantization = increments + loads;
            int carry = states + loads;
            if (row < states) {
                System.arraycopy(plant.a()[row], 0, a[row], 0, states);
                System.arraycopy(plant.b()[row], 0, b[row], 0, inputs);
                e[row][row] = 1;
                for (int axis = 0; axis < loads; axis++) {
                    e[row][disturbance + axis] = plant.e()[row][axis];
                }
            } else if (row < carry) {
                int axis = row - states;
                a[row][row] = 1;
                e[row][increments + axis] = 1;
                // d_hat+=d_hat+Ld*(y_next-A0*y-B0*u-E0*d_hat); the whole plant is measured.
                for (int measured = 0; measured < states; measured++) {
                    double gain = l[states + axis][measured];
                    e[row][measured] = -gain;
                    e[row][2 * states + measured] = -gain;
                    for (int state = 0; state < states; state++) {
                        a[row][state] -= gain * (plant.a()[measured][state] - nominal.a()[measured][state]);
                        e[row][states + state] += gain * nominal.a()[measured][state];
                    }
                    for (int input = 0; input < inputs; input++) {
                        b[row][input] -= gain * (plant.b()[measured][input] - nominal.b()[measured][input]);
                    }
                    for (int load = 0; load < loads; load++) {
                        a[row][states + load] -= gain * nominal.e()[measured][load];
                        e[row][disturbance + load] -= gain
                            * (plant.e()[measured][load] - nominal.e()[measured][load]);
                    }
                }
            } else {
                e[row][quantization + row - carry] = 1;
                return ++row == a.length;
            }
            for (int input = 0; input < inputs; input++) {
                a[row][carry + input] = b[row][input];
                e[row][quantization + input] = -b[row][input];
                for (int state = 0; state < states; state++) {
                    e[row][states + state] -= b[row][input] * plant.k()[input][state];
                }
                for (int axis = 0; axis < loads; axis++) {
                    e[row][disturbance + axis] += b[row][input] * f[input][axis];
                }
            }
            return ++row == a.length;
        }

        ClosedLoop.Variant result(double[][] k) {
            if (row != a.length) {
                throw new IllegalStateException("Unfinished joint plant/observer variant");
            }
            return new ClosedLoop.Variant(a, b, gain(k, f), e);
        }
    }
}
