package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.util.Mth;

/** Propeller bearing equations from Create Aeronautics 1.3.2. */
public final class CraftPhysics {
    private CraftPhysics() {
    }

    public static double angular(double rpm) {
        return rpm * 0.3;
    }

    public static double propeller(double rotation, double sign, double thrust, double airflow,
                                   double axialVelocity, double pressure) {
        if (Math.abs(rotation) <= 0.01) {
            return 0;
        }
        double q = sign * rotation * 3.3333333;
        double air = airflow * q;
        double scaling = Math.abs(air) <= 0.001 ? 1 : Mth.clamp((air + axialVelocity) / air, 0, 1);
        return -thrust * q * pressure * scaling;
    }
}
