package io.github.izakyl.folkways.core.solve.api;

import net.minecraft.world.phys.Vec3;

final class SolverVectors {
    private SolverVectors() {
    }

    static Vector3 vector(Vec3 value) {
        if (value == null) {
            throw new IllegalArgumentException("Missing required value");
        }
        return new Vector3(value.x, value.y, value.z);
    }

    static Vec3 game(Vector3 value) {
        return new Vec3(value.x(), value.y(), value.z());
    }
}
