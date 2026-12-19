package io.github.izakyl.folkways.core.solve.api;

import net.minecraft.world.phys.Vec3;

import static io.github.izakyl.folkways.core.solve.api.SolverVectors.game;
import static io.github.izakyl.folkways.core.solve.api.SolverVectors.vector;

/** Independent actuator travel along three axes in the same frame as the target. */
public final class Kinematics {

    private Kinematics() {
    }

    public record Range(double min, double max) implements AxisTravel.Range {
        public Range {
            if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) {
                throw new IllegalArgumentException("Invalid axis range");
            }
        }
    }

    public record Target(Vec3 travel, boolean reachable) {
    }

    /** An actuator's zero position, signed displacement per unit of travel, and travel limits. */
    public record Axis(double origin, double displacement, Range travel) implements AxisTravel.Axis {
        public Axis {
            if (!Double.isFinite(origin) || !Double.isFinite(displacement) || displacement == 0) {
                throw new IllegalArgumentException("Invalid axis calibration");
            }
            if (!Double.isFinite(origin + travel.min() * displacement)
                || !Double.isFinite(origin + travel.max() * displacement)) {
                throw new IllegalArgumentException("Invalid axis endpoints");
            }
        }

        public double coordinate(double extension) {
            return origin + extension * displacement;
        }
    }

    /** Computes actuator travel from a target measured in the actuators' coordinate frame. */
    public static Target solve(Axis x, Axis y, Axis z, Vec3 target) {
        return target(AxisTravel.solve(x, y, z, vector(target)));
    }

    public static Target solve(Range x, Range y, Range z, Vec3 target) {
        return target(AxisTravel.solve(x, y, z, vector(target)));
    }

    private static Target target(AxisTravel.Target result) {
        return new Target(game(result.travel()), result.reachable());
    }
}
