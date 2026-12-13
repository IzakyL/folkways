package io.github.izakyl.folkways.core.solve.control;

import io.github.izakyl.folkways.core.solve.control.CraftModel.State;
import io.github.izakyl.folkways.core.solve.control.CraftModel.Wrench;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;

/** Discrete position and attitude servos followed by bounded allocation to independent terminals. */
public final class AirshipPilot {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);
    private static final double[] POSITION = gains(.16, 1);
    private static final double[] ATTITUDE = gains(4, 3);
    private Vec3 previousPosition;
    private final double mass;
    private final Matrix3d inertia;
    private final Vec3 forward;
    private final double[][] columns;

    public AirshipPilot(double mass, Matrix3d inertia, Vec3 forward, List<Wrench> fullOutputs) {
        this.mass = mass;
        this.inertia = new Matrix3d(inertia);
        this.forward = forward;
        columns = fullOutputs.stream().map(Wrench::values).toArray(double[][]::new);
    }

    // A world position or a world velocity in blocks per second. Heading uses Minecraft yaw in degrees.
    public record Target(Vec3 value, boolean velocity, double yaw) {
    }

    private static double[] gains(double position, double rate) {
        double dt = 1.0 / 20;
        var solve = new Riccati.Synthesis(new double[][] {{1, dt}, {0, 1}}, new double[][] {{dt * dt / 2}, {dt}},
            new double[][] {{position, 0}, {0, rate}}, new double[][] {{1}});
        while (!solve.step()) {
            // Once at class initialization, for the two fixed double integrators.
        }
        return solve.result().k()[0];
    }

    public double heading(State state) {
        Vec3 nose = state.world(forward);
        return Math.toDegrees(Math.atan2(-nose.x, nose.z));
    }

    public boolean ready(double gravity) {
        if (!(mass > 0 && gravity > 0) || columns.length == 0 || columns.length > 64) {
            return false;
        }
        // Reserve lift for arrest and test both signs of translation and yaw under load.
        double weight = gravity * mass;
        if (!possible(new Wrench(UP.scale(weight * 1.1), Vec3.ZERO), weight)) {
            return false;
        }
        for (int sign : new int[] {-1, 1}) {
            for (Vec3 axis : List.of(SOUTH, new Vec3(1, 0, 0))) {
                if (!possible(new Wrench(UP.scale(weight).add(axis.scale(sign * mass * .25)), Vec3.ZERO), weight)) {
                    return false;
                }
            }
            if (!possible(new Wrench(UP.scale(weight), torque(UP.scale(.05 * sign))), weight)) {
                return false;
            }
        }
        return true;
    }

    private boolean possible(Wrench demand, double weight) {
        double[] error = demand.values();
        double[] control = allocate(demand);
        for (int i = 0; i < columns.length; i++) {
            for (int j = 0; j < error.length; j++) {
                error[j] -= control[i] * columns[i][j];
            }
        }
        for (double residual : error) {
            if (!Double.isFinite(residual) || Math.abs(residual) > weight * 1e-5) {
                return false;
            }
        }
        return true;
    }

    private Vec3 torque(Vec3 acceleration) {
        return CraftModel.vector(inertia.transform(CraftModel.joml(acceleration)));
    }

    public double[] step(State state, Target target, Vec3 gravity) {
        Vec3 velocity = target.velocity ? target.value
            : target.value.subtract(state.position()).scale(POSITION[0] / POSITION[1]);
        if (velocity.length() > 8) {
            velocity = velocity.normalize().scale(8);
        }
        // Sable reports instantaneous velocity at the substep boundary. The tick average avoids
        // a constant altitude error when propulsion and gravity act at different substeps.
        Vec3 measured = previousPosition == null ? state.velocity() : state.position().subtract(previousPosition).scale(20);
        previousPosition = state.position();
        Vec3 acceleration = velocity.subtract(measured).scale(POSITION[1]);
        Vec3 force = state.local(acceleration.subtract(gravity)).scale(mass);
        double yaw = Math.toRadians(heading(state) - target.yaw);
        Vec3 tilt = UP.cross(state.local(UP));
        Vec3 rotation = tilt.add(0, Math.atan2(Math.sin(yaw), Math.cos(yaw)), 0);
        Vec3 angular = rotation.scale(ATTITUDE[0]).subtract(state.angularVelocity().scale(ATTITUDE[1]));
        return allocate(new Wrench(force, torque(angular)));
    }

    private double[] allocate(Wrench demand) {
        var fit = new PriorityFit(columns, demand.values(), UP, forward);
        while (!fit.step()) {
            // PriorityFit bounds iterations by the number of terminals.
        }
        return fit.result();
    }
}
