package io.github.izakyl.folkways.core.solve.control;

/** Dense row-major algebra with resumable products, pivoted solves and Cholesky. */
final class Linear {
    private Linear() {
    }

    static double[][] identity(int size) {
        double[][] result = new double[size][size];
        for (int i = 0; i < size; i++) {
            result[i][i] = 1;
        }
        return result;
    }

    static double[][] copy(double[][] source) {
        double[][] result = new double[source.length][];
        for (int row = 0; row < source.length; row++) {
            result[row] = source[row].clone();
        }
        return result;
    }

    static double[][] transpose(double[][] source) {
        double[][] result = new double[source[0].length][source.length];
        for (int row = 0; row < source.length; row++) {
            for (int column = 0; column < source[row].length; column++) {
                result[column][row] = source[row][column];
            }
        }
        return result;
    }

    static double[][] add(double[][] left, double[][] right) {
        return add(left, right, 1);
    }

    static double[][] add(double[][] left, double[][] right, double scale) {
        double[][] result = copy(left);
        for (int row = 0; row < result.length; row++) {
            for (int column = 0; column < result[row].length; column++) {
                result[row][column] += scale * right[row][column];
            }
        }
        return result;
    }

    static double[][] multiply(double[][] left, double[][] right) {
        var work = new Product(left, right);
        while (!work.step()) {
            // Synchronous convenience for small matrices; synthesis can retain Product across budget slices.
        }
        return work.result();
    }

    static double[] multiply(double[][] matrix, double[] vector) {
        double[] result = new double[matrix.length];
        for (int row = 0; row < matrix.length; row++) {
            for (int column = 0; column < vector.length; column++) {
                result[row] += matrix[row][column] * vector[column];
            }
        }
        return result;
    }

    /** Conventional AX=B, with each column of B a right-hand side. */
    static double[][] solve(double[][] matrix, double[][] right) {
        var work = new Solve(matrix, right);
        while (!work.step()) {
            // Small synchronous callers share the budgeted solver's scaling and pivot convention.
        }
        return work.result();
    }

    /** Equilibration, one elimination row, or one back-substitution row per budget item. */
    static final class Solve {
        private final double[][] a;
        private final double[][] b;
        private final double[] columns;
        private int stage;
        private int row;
        private int column;

        Solve(double[][] matrix, double[][] right) {
            a = copy(matrix);
            b = copy(right);
            columns = new double[a.length];
        }

        boolean step() {
            if (stage == 0) {
                double scale = 0;
                for (double value : a[row]) {
                    scale = Math.max(scale, Math.abs(value));
                }
                if (!(scale > 0) || !Double.isFinite(scale)) {
                    throw new IllegalArgumentException("Singular or non-finite linear system");
                }
                for (int k = 0; k < a.length; k++) {
                    a[row][k] /= scale;
                    columns[k] = Math.max(columns[k], Math.abs(a[row][k]));
                }
                for (int k = 0; k < b[row].length; k++) {
                    b[row][k] /= scale;
                }
                if (++row == a.length) {
                    stage = 1;
                    row = 0;
                }
            } else if (stage == 1) {
                for (int k = 0; k < a.length; k++) {
                    if (!(columns[k] > 0)) {
                        throw new IllegalArgumentException("Singular linear system");
                    }
                    a[row][k] /= columns[k];
                }
                if (++row == a.length) {
                    stage = 2;
                    row = 0;
                }
            } else if (stage == 2) {
                if (row == 0) {
                    int pivot = column;
                    for (int k = column + 1; k < a.length; k++) {
                        if (Math.abs(a[k][column]) > Math.abs(a[pivot][column])) {
                            pivot = k;
                        }
                    }
                    // Equilibration makes the largest matrix entry one; same pivot guard as TrimSolve.solve.
                    if (!Double.isFinite(a[pivot][column]) || Math.abs(a[pivot][column]) <= 1.0e-14) {
                        throw new IllegalArgumentException("Singular linear system");
                    }
                    double[] swap = a[pivot];
                    a[pivot] = a[column];
                    a[column] = swap;
                    swap = b[pivot];
                    b[pivot] = b[column];
                    b[column] = swap;
                    row = column + 1;
                } else {
                    double factor = a[row][column] / a[column][column];
                    if (factor != 0) {
                        for (int k = column; k < a.length; k++) {
                            a[row][k] -= factor * a[column][k];
                        }
                        for (int k = 0; k < b[row].length; k++) {
                            b[row][k] -= factor * b[column][k];
                        }
                    }
                    row++;
                }
                if (row == a.length) {
                    row = 0;
                    if (++column == a.length) {
                        stage = 3;
                        row = a.length - 1;
                    }
                }
            } else if (stage == 3) {
                for (int k = 0; k < b[row].length; k++) {
                    double value = b[row][k];
                    for (int j = row + 1; j < a.length; j++) {
                        value -= a[row][j] * b[j][k];
                    }
                    b[row][k] = value / a[row][row];
                }
                if (--row < 0) {
                    row = 0;
                    stage = 4;
                }
            } else if (stage == 4) {
                for (int k = 0; k < b[row].length; k++) {
                    b[row][k] /= columns[row];
                }
                if (++row == a.length) {
                    stage = 5;
                }
            }
            return stage == 5;
        }

        double[][] result() {
            if (stage != 5) {
                throw new IllegalStateException("Unfinished linear solve");
            }
            return b;
        }
    }

    static double[][] symmetric(double[][] matrix) {
        double[][] result = copy(matrix);
        for (int row = 0; row < result.length; row++) {
            for (int column = 0; column < row; column++) {
                double value = (matrix[row][column] + matrix[column][row]) / 2;
                result[row][column] = value;
                result[column][row] = value;
            }
        }
        return result;
    }

    /** Lower triangular L, one factorization row per work item. */
    static final class Cholesky {
        private final double[][] matrix;
        private final double[][] result;
        private int row;

        Cholesky(double[][] matrix) {
            this.matrix = matrix;
            result = new double[matrix.length][matrix.length];
        }

        boolean step() {
            if (row == matrix.length) {
                return true;
            }
            for (int column = 0; column <= row; column++) {
                double value = (matrix[row][column] + matrix[column][row]) / 2;
                for (int k = 0; k < column; k++) {
                    value -= result[row][k] * result[column][k];
                }
                if (row == column) {
                    if (!(value > 0) || !Double.isFinite(value)) {
                        throw new IllegalArgumentException("Non-positive definite matrix");
                    }
                    result[row][column] = Math.sqrt(value);
                } else {
                    result[row][column] = value / result[column][column];
                }
            }
            return ++row == matrix.length;
        }

        double[][] result() {
            if (row != matrix.length) {
                throw new IllegalStateException("Unfinished Cholesky factorization");
            }
            return result;
        }
    }

    static double norm(double[][] matrix) {
        double result = 0;
        for (double[] row : matrix) {
            double total = 0;
            for (double value : row) {
                if (!Double.isFinite(value)) {
                    return Double.POSITIVE_INFINITY;
                }
                total += Math.abs(value);
            }
            result = Math.max(result, total);
        }
        return result;
    }

    /** A work item computes one output row, independent of the number of state rows. */
    static final class Product {
        private final double[][] left;
        private final double[][] right;
        private final double[][] result;
        private int row;

        Product(double[][] left, double[][] right) {
            if (left[0].length != right.length) {
                throw new IllegalArgumentException("Matrix dimensions differ");
            }
            this.left = left;
            this.right = right;
            result = new double[left.length][right[0].length];
        }

        boolean step() {
            if (row == result.length) {
                return true;
            }
            for (int k = 0; k < right.length; k++) {
                double value = left[row][k];
                for (int column = 0; column < result[row].length; column++) {
                    result[row][column] += value * right[k][column];
                }
            }
            row++;
            return row == result.length;
        }

        double[][] result() {
            if (row != result.length) {
                throw new IllegalStateException("Unfinished matrix product");
            }
            return result;
        }
    }
}
