package io.github.izakyl.folkways.core.solve.control;

/**
 * A discrete linear plant {@code x' = A x + B u + E d}: state transition, input and disturbance matrices, all
 * indexed by the state rows of one {@link Layout}.
 */
record Plant(double[][] a, double[][] b, double[][] e) {

    int states() {
        return a.length;
    }

    int inputs() {
        return b[0].length;
    }

    int disturbances() {
        return e[0].length;
    }
}
