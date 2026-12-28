package io.github.izakyl.folkways.core.solve.api;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class SolverMathTest {

    @Test
    public void bothArcsReachTheSameTarget() {
        var model = new Ballistics.Model(5, 0.12, 0.99);
        var target = new Vec3(-18, 6, 48);
        var shots = Ballistics.solve(model, target);
        assertEquals(2, shots.size());
        for (var shot : shots) {
            var point = Ballistics.position(model, shot.aim(), shot.ticks());
            assertEquals(0, point.distanceTo(target), 1e-7);
        }
    }

    @Test
    public void jointSolutionsRespectTheSameLimitsAsIndependentAxes() {
        var limits = new Kinematics.Range(0, 3);
        var axis = new Vec3(1, 0, 0);
        var target = axis.scale(5);
        var chain = new Chains.Chain(List.of(new Chains.Prismatic(axis, limits)), Vec3.ZERO, axis);
        var result = Chains.solve(chain, target, null, Chains.Options.DEFAULT);
        var clipped = Kinematics.solve(limits, limits, limits, target);
        assertFalse(result.reached());
        assertFalse(clipped.reachable());
        assertEquals(clipped.travel(), Chains.forward(chain, result.values()).tip());
    }
}
