package io.github.izakyl.folkways.core.solve.api;

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class SolverMathTest {
    private record Model(double speed, double gravity, double retention) implements FlightPath.Model {
    }

    private record Range(double min, double max) implements AxisTravel.Range {
    }

    @Test
    public void bothArcsReachTheSameTarget() {
        var model = new Model(5, 0.12, 0.99);
        var target = new Vector3(-18, 6, 48);
        var shots = FlightPath.solve(model, target);
        assertEquals(2, shots.size());
        for (var shot : shots) {
            var point = FlightPath.position(model, shot.aim(), shot.ticks());
            assertEquals(0, point.subtract(target).length(), 1e-7);
        }
    }

    @Test
    public void jointSolutionsRespectTheSameLimitsAsIndependentAxes() {
        var limits = new Range(0, 3);
        var axis = new Vector3(1, 0, 0);
        var target = axis.scale(5);
        var chain = new JointSolver.Chain(List.of(new JointSolver.Prismatic(axis, limits)), Vector3.ZERO, axis);
        var result = JointSolver.solve(chain, target, null, new JointSolver.Options(144, 1e-4, null, 1));
        var clipped = AxisTravel.solve(limits, limits, limits, target);
        assertFalse(result.reached());
        assertFalse(clipped.reachable());
        assertEquals(clipped.travel(), JointSolver.forward(chain, result.values()).tip());
    }
}
