package io.github.izakyl.folkways.core.travel.internal.graph;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public final class StrongComponentsTest {

    @Test
    public void oneWayCrossingSeparatesTheTwoRoundTrips() {
        // 0 <-> 1 -> 2 <-> 3, with an isolated fifth cell.
        long[] positions = {5, -2, 7, 4, 1};
        int[] head = {0, 1, 3, 4, 5, 5};
        int[] to = {1, 0, 2, 3, 2};
        assertArrayEquals(new int[] {1, 1, 3, 3, 4}, StrongComponents.of(positions, head, to));
    }
}
