package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;

/** Synthetic craft models for the model-layer tests: no world, no calibration. */
final class Crafts {
    private Crafts() {
    }

    /** Four lift rotors at the corners of a 2x2 square and, with {@code yaw}, two lateral yaw thrusters. */
    static CraftModel model(boolean yaw) {
        return model(yaw, 10);
    }

    static CraftModel model(boolean yaw, double liftRpm) {
        List<CraftModel.ControlPoint> controls = new ArrayList<>();
        List<CraftModel.Part> parts = new ArrayList<>();
        for (int i = 0; i < (yaw ? 6 : 4); i++) {
            BlockPos pos = new BlockPos(i, 0, 0);
            controls.add(new CraftModel.ControlPoint(pos, pos.above(), CraftModel.Channel.PROPELLERS, 1));
            Vec3 arm = i < 4 ? new Vec3(i % 2 == 0 ? -1 : 1, 0, i / 2 == 0 ? -1 : 1)
                : new Vec3(0, 0, i == 4 ? -1 : 1);
            parts.add(new CraftModel.Propeller(pos, arm, i < 4 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0),
                i, i < 4 ? liftRpm : 2, 0, 0, -1, 0.15, 1, 10));
        }
        return new CraftModel(10, Vec3.ZERO, new Matrix3d().scaling(10), new Vec3(4, 2, 6),
            new Vec3(0, 0, 1), controls, parts);
    }

    /** Unit gravity, unit pressure, two substeps, no drag. */
    static CraftModel.Environment environment() {
        return new CraftModel.Environment(pos -> new Vec3(0, -1, 0), pos -> 1, 2, 0);
    }

    /** The seeded generated-flight structures of the original reference evidence. */
    static CraftModel generated(int wanted) {
        var random = new Random(0x4149524c494e45L);
        CraftModel result = null;
        for (int sample = 0; sample <= wanted; sample++) {
            double mass = 8 + random.nextDouble() * 72;
            double x = 1.5 + random.nextDouble() * 2;
            double z = 2 + random.nextDouble() * 3;
            double liftRatio = sample % 8 == 1 ? 2 : sample % 8 < 3 ? 0.15 : 1.4 + random.nextDouble() * 1.6;
            double forwardRatio = sample % 8 == 2 ? 0 : 0.2 + random.nextDouble() * 0.4;
            boolean unbalanced = sample % 8 == 1;
            var size = new Vec3(x * 2 + 2, 5, z * 2 + 2);
            var points = new ArrayList<CraftModel.ControlPoint>();
            var parts = new ArrayList<CraftModel.Part>();
            for (int rotor = 0; rotor < 6; rotor++) {
                var pos = new BlockPos(rotor, 0, 0);
                points.add(new CraftModel.ControlPoint(pos, pos, CraftModel.Channel.PROPELLERS,
                    1 + random.nextInt(3)));
                Vec3 arm = rotor < 4 ? new Vec3(unbalanced ? 0 : rotor % 2 == 0 ? -x : x, 0,
                    rotor / 2 == 0 ? -z : z) : new Vec3(unbalanced ? 0 : rotor == 4 ? -x : x, 0, 0);
                Vec3 direction = rotor < 4 ? new Vec3(0, 1, 0) : new Vec3(0, 0, -1);
                double rpm = 96 + random.nextInt(225);
                double thrust = mass * 11 * (rotor < 4 ? liftRatio / 4 : forwardRatio / 2) / rpm;
                parts.add(new CraftModel.Propeller(pos, arm, direction, rotor, rpm, 0, 0, -1,
                    0.08 + random.nextDouble() * 0.12, thrust, 0.2 + random.nextDouble() * 0.6));
            }
            if (sample % 8 >= 3 && sample % 3 == 0) {
                int count = 4 * (1 + random.nextInt(5));
                for (int sail = 0; sail < count; sail++) {
                    Vec3 arm = new Vec3(sail % 2 == 0 ? -x : x, 0, sail % 4 < 2 ? -z : z);
                    parts.add(new CraftModel.Sail(new BlockPos(sail, 1, 0), arm, new Vec3(0, -1, 0),
                        0.75, 0.068882026, 0.475));
                }
            }
            if (sample % 8 >= 3 && sample % 4 == 0) {
                double gas = mass * (0.1 + random.nextDouble() * 0.3);
                parts.add(new CraftModel.Balloon(new BlockPos(0, 2, 0), Vec3.ZERO, new Matrix3d().zero(),
                    gas * 2, false, List.of(new CraftModel.Gas(gas, 1, 20, 40, 0, 0, gas,
                        new int[0], new double[0]))));
            }
            var inertia = new Matrix3d().scaling(mass * (size.y * size.y + size.z * size.z) / 12,
                mass * (size.x * size.x + size.z * size.z) / 12, mass * (size.x * size.x + size.y * size.y) / 12);
            result = new CraftModel(mass, new Vec3(0, 96.5, 0), inertia, size, new Vec3(0, 0, -1), points, parts);
        }
        return result;
    }
}
