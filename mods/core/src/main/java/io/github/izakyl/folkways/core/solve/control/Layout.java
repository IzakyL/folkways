package io.github.izakyl.folkways.core.solve.control;

/**
 * What the synthesis needs to know about a plant's state coordinates beyond its matrices.
 *
 * @param states the physical error coordinates
 * @param disturbances the constant disturbance axes an observer estimates
 * @param references the state coordinates held at zero error in steady state; the others may settle wherever a
 *                   constant disturbance is balanced
 * @param responses for each disturbance axis, the state rows it acts on directly within one step
 */
record Layout(int states, int disturbances, int[] references, int[][] responses) {

    /**
     * A free rigid body: position, velocity, body rotation vector, body angular velocity (12 states), disturbed by a
     * world force and a body torque. Position and heading are held; pitch and roll may tilt to balance a constant
     * force.
     */
    static final Layout RIGID_BODY = new Layout(12, 6, new int[] {0, 1, 2, 7},
        new int[][] {{3, 4, 5}, {3, 4, 5}, {3, 4, 5}, {9, 10, 11}, {9, 10, 11}, {9, 10, 11}});

    Layout {
        if (responses.length != disturbances) {
            throw new IllegalArgumentException("one response row set per disturbance axis");
        }
        references = references.clone();
        responses = responses.clone();
    }
}
