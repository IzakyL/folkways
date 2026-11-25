package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.world.phys.Vec3;

/** Source equations for Sable 2.0.6, Aeronautics/Offroad/Simulated 1.3.2. Units: blocks, seconds, RPM. */
public final class CraftPhysics {
    private CraftPhysics() {
    }

    public static double transmission(int input) {
        int u = Math.clamp(input, 0, 15);
        return u == 15 ? 1 : u / 16.0;
    }

    public static double angular(double rpm) {
        return rpm * 0.3;
    }

    public static double chase(double current, double target, double fraction) {
        return current + fraction * (target - current);
    }

    public static double propeller(double rotation, double sign, double thrust, double airflow,
                                   double axialVelocity, double pressure) {
        if (Math.abs(rotation) <= 0.01) {
            return 0;
        }
        double q = sign * rotation * 3.3333333;
        double air = airflow * q;
        double scaling = Math.abs(air) <= 0.001 ? 1 : Math.clamp((air + axialVelocity) / air, 0, 1);
        return -thrust * q * pressure * scaling;
    }

    // DRAG in Sable already contains dt when subtracted from velocity in its lift expression.
    public static Vec3 sail(Vec3 velocity, Vec3 normal, double parallel, double directionless,
                            double lift, double pressure, double dt) {
        Vec3 drag = normal.scale(normal.dot(velocity) * parallel * pressure * dt);
        return drag.add(velocity.scale(directionless * pressure * dt))
            .add(normal.scale(velocity.subtract(drag).length() * lift * pressure * dt)).scale(-1 / dt);
    }

    public static double gas(double amount, double target, double capacity, double filling, double emptying,
                             double adjustment, double range) {
        double error = target - amount;
        double nudge = error > 0 ? error / filling : error < 0 ? error / emptying : 0;
        if (adjustment > 0 && range > 0 && capacity > 0) {
            double x = error / (capacity * range);
            nudge *= 1 + adjustment / (1 + 3 * x * x);
        }
        return amount + nudge;
    }

    /** Offroad's suspension travel: the spring's rest length and its full compression. */
    public static final double SUSPENSION = 0.65;
    /** Offroad adds this to the cast distance before subtracting the tire radius. */
    public static final double SPRING_OFFSET = SUSPENSION / 6;
    /** Beyond the spring's rest length Offroad keeps applying damping and friction for this much more cast. */
    public static final double TOUCH_BAND = 0.25;
    /** Offroad's full steering deflection, pi/4 * 2/3. */
    public static final double STEERING = Math.PI / 6;

    /** Whether Offroad applies any wheel force at this cast distance (wheel center to terrain). */
    public static boolean touching(double extension, double radius) {
        return extension <= SUSPENSION + radius + TOUCH_BAND;
    }

    /** Spring compression (0 to {@link #SUSPENSION}) at this cast distance. */
    public static double compression(double extension, double radius) {
        return SUSPENSION - Math.clamp(SPRING_OFFSET + extension - radius, 0, SUSPENSION);
    }

    /** Cast distance at which the spring starts to compress. */
    public static double reach(double radius) {
        return radius + SUSPENSION - SPRING_OFFSET;
    }

    public static double steering(int left, int right) {
        return -(left - right) / 15.0 * STEERING;
    }

    /** Offroad's block friction fudge: slippery blocks keep a tenth of full grip. */
    public static double friction(double real) {
        return real < 1 ? 0.1 + 0.9 * real : real;
    }

    /** Offroad's per-wheel load scaling: light airframes get a proportionally softer wheel. */
    public static double scaling(double normalMass, double strength) {
        return Math.min(normalMass / strength, 1) * 10;
    }

    /** Spring rate (force per block of compression). */
    public static double springRate(double strength, double normalMass) {
        return strength * scaling(normalMass, strength) * 40;
    }

    /** Suspension damping (force per block/s along the body's up axis). */
    public static double damping(double strength, double normalMass) {
        return strength * scaling(normalMass, strength);
    }

    /**
     * Viscous rolling coefficient (force per block/s along the rolling direction) at a brake fraction on a surface
     * of effective friction {@code friction}. Load-independent: Offroad has no Coulomb friction.
     */
    public static double rolling(double strength, double normalMass, double friction, double brake) {
        return (0.075 + brake * 0.3) * Math.min(friction, 1) * strength * scaling(normalMass, strength) * 2;
    }

    /** Viscous side coefficient (force per block/s along the axle). */
    public static double side(double strength, double normalMass, double friction) {
        return 0.6 * friction * strength * scaling(normalMass, strength) * 2;
    }

    /**
     * Offroad's wheel force in body axes at the wheel center: spring plus damping along the contact normal, viscous
     * rolling friction and drive along the (steered) rolling direction, viscous side friction along the axle.
     * {@code velocity} is the wheel center's velocity in body axes, {@code friction} the effective coefficient.
     */
    public static Vec3 wheel(Vec3 velocity, Vec3 forward, Vec3 side, Vec3 contactNormal, double compression,
                             double strength, double normalMass, double friction, double brake, double rpm) {
        double spring = compression * springRate(strength, normalMass) - velocity.y * damping(strength, normalMass);
        double surface = Math.min(friction, 1);
        return contactNormal.scale(spring)
            .add(forward.scale(-velocity.dot(forward) * rolling(strength, normalMass, friction, brake)
                + rpm * (1 - brake) * surface * 1.75))
            .add(side.scale(-velocity.dot(side) * side(strength, normalMass, friction)));
    }
}
