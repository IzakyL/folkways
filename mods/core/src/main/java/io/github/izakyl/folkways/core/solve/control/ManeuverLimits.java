package io.github.izakyl.folkways.core.solve.control;

/** Starting kinematic limits of a planned or steady maneuver; every value positive. */
public record ManeuverLimits(double cruiseSpeed, double climbRate, double descentRate, double acceleration,
                             double verticalAcceleration, double lateralAcceleration, double jerk,
                             double yawAcceleration) {
    static final double MINIMUM_SPEED = 0.2;
    /** Shortest smooth primitive; keeps knot spacing and the derivative stencil inside every primitive. */
    static final double MINIMUM_DURATION = 0.2;

    public ManeuverLimits {
        for (double value : new double[] {cruiseSpeed, climbRate, descentRate, acceleration, verticalAcceleration,
                lateralAcceleration, jerk, yawAcceleration}) {
            if (!Double.isFinite(value) || value <= 0) {
                throw new IllegalArgumentException("Invalid mission limits");
            }
        }
    }

    /**
     * The certified plan's surveyed limits. Jerk starts at the acceleration limit times the slowest attitude
     * bandwidth: a trim attitude cannot be tilted faster than its loop closes.
     */
    static ManeuverLimits of(FlightPlan plan) {
        var limits = plan.limits();
        double acceleration = Math.min(limits.forwardAcceleration(), limits.deceleration());
        double bandwidth = Math.min(limits.frequencies().x, Math.min(limits.frequencies().y,
            limits.frequencies().z));
        double descent = limits.descentRate() > 0 ? limits.descentRate() : plan.climbRate();
        return new ManeuverLimits(Math.max(plan.cruiseSpeed(), MINIMUM_SPEED), plan.climbRate(), descent,
            acceleration, limits.verticalAcceleration(), limits.lateralAcceleration(),
            Math.min(acceleration, limits.verticalAcceleration()) * bandwidth, limits.angularAcceleration().y);
    }

    public ManeuverLimits scaled(double factor) {
        return new ManeuverLimits(cruiseSpeed, climbRate, descentRate, acceleration * factor,
            verticalAcceleration * factor, lateralAcceleration * factor, jerk * factor * factor,
            yawAcceleration * factor);
    }
}
