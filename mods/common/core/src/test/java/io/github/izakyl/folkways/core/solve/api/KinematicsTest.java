package io.github.izakyl.folkways.core.solve.api;

import io.github.izakyl.folkways.core.solve.api.Kinematics.Axis;
import io.github.izakyl.folkways.core.solve.api.Kinematics.Range;
import io.github.izakyl.folkways.core.solve.api.Kinematics.Target;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class KinematicsTest {

    @Test
    public void clampsEachAxisAndIncludesEndpoints() {
        Range x = new Range(-3, 5);
        Range y = new Range(-8, 0);
        Range z = new Range(2, 9);
        assertEquals(new Target(new Vec3(-3, 0, 9), true), Kinematics.solve(x, y, z, new Vec3(-3, 0, 9)));
        assertEquals(new Target(new Vec3(-3, -8, 9), false), Kinematics.solve(x, y, z, new Vec3(-7, -10, 100)));
        assertEquals(new Target(new Vec3(5, 0, 2), false), Kinematics.solve(x, y, z, new Vec3(7, 10, -100)));
        assertEquals(new Target(new Vec3(1, -4, 6), true), Kinematics.solve(x, y, z, new Vec3(1, -4, 6)));
    }

    @Test
    public void convertsCoordinatesToAxisTravel() {
        Axis x = new Axis(12, 2, new Range(0, 4));
        Axis y = new Axis(20, -1, new Range(0, 10));
        Axis z = new Axis(-6, -0.5, new Range(0, 8));

        assertEquals(new Target(new Vec3(2, 6, 4), true), Kinematics.solve(x, y, z, new Vec3(16, 14, -8)));
        assertEquals(new Target(new Vec3(4, 0, 8), true), Kinematics.solve(x, y, z, new Vec3(20, 20, -10)));
        assertEquals(new Target(new Vec3(0, 10, 8), false), Kinematics.solve(x, y, z, new Vec3(11, 8, -11)));
        assertEquals(14, y.coordinate(6), 0);
    }
}
