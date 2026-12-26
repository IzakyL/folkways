package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Position and velocity in world axes. Angular velocity and wrenches in body axes. */
public final class CraftModel {
    private CraftModel() {
    }

    public record Wrench(Vec3 force, Vec3 torque) {
        public double[] values() {
            return new double[] {force.x, force.y, force.z, torque.x, torque.y, torque.z};
        }
    }

    public record State(Vec3 position, Quaterniond orientation, Vec3 velocity, Vec3 angularVelocity) {
        public static State rest(Vec3 position) {
            return new State(position, new Quaterniond(), Vec3.ZERO, Vec3.ZERO);
        }

        public Vec3 world(Vec3 body) {
            return vector(orientation.transform(joml(body)));
        }

        public Vec3 local(Vec3 world) {
            return vector(orientation.transformInverse(joml(world)));
        }
    }

    public static Vec3 vector(Vector3dc vector) {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }

    public static Vector3d joml(Vec3 vector) {
        return new Vector3d(vector.x, vector.y, vector.z);
    }
}
