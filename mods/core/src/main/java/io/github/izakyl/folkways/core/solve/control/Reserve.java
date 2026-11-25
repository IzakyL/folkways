package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.world.phys.Vec3;

/**
 * Simultaneous correction reserve per axis, in normalized units: {@code support} and {@code longitudinal} are
 * fractions of the weight (or of the required force along that axis when larger), {@code pitch}, {@code roll}
 * and {@code yaw} fractions of the weight times the half diagonal (or of the required moment when larger). Every
 * corner of the box must be reachable at once ({@link Trim.ReserveCheck}).
 *
 * <p>Vertical, pitch and roll keep a large reserve because losing any of them loses the aircraft. Yaw does not:
 * at hover heading is held loosely and turned slowly ({@link ManeuverLimits#yawAcceleration}), and most
 * airframes get their yaw from control surfaces and differential forward thrust that do little at hover.
 */
record Reserve(double support, double longitudinal, double pitch, double roll, double yaw) {
    /** Yaw's share of the steady trim reserve: weak hover yaw only slows heading changes. */
    static final double TRIM_YAW_SHARE = 0.25;
    /**
     * The reserve every knot of a planned route keeps on top of its maneuver: a tenth of the weight in support, 8% of
     * weight times half diagonal in pitch and roll, all at once, and a quarter percent in yaw (the steady trim's own
     * yaw share). An adapter's hover acceptance must admit at least this box at hover with room for maneuvers. No
     * longitudinal reserve: horizontal corrections are tilts.
     */
    static final Reserve ROUTE = new Reserve(0.10, 0, 0.08, 0.08, 0.0025);

    Reserve {
        for (double value : new double[] {support, longitudinal, pitch, roll, yaw}) {
            if (!Double.isFinite(value) || value < 0 || value > 1) {
                throw new IllegalArgumentException("Invalid reserve");
            }
        }
    }

    /**
     * The steady trim admission box: the configured reserve on support, pitch and roll, a quarter of it on yaw and
     * none on the longitudinal force. At a fixed attitude a multirotor has no horizontal force at all: it corrects
     * horizontally by tilting, which the pitch and roll reserves cover, exactly like the lateral axis.
     */
    static Reserve trim(double reserve) {
        return new Reserve(reserve, 0, reserve, reserve, reserve * TRIM_YAW_SHARE);
    }

    /** Every axis times {@code factor}, capped at the whole range. */
    Reserve scaled(double factor) {
        return new Reserve(Math.min(1, support * factor), Math.min(1, longitudinal * factor),
            Math.min(1, pitch * factor), Math.min(1, roll * factor), Math.min(1, yaw * factor));
    }

    /** Moment reserves on the body axes (x, y, z) of an airframe whose forward axis is {@code forward}. */
    Vec3 body(Vec3 forward) {
        // Body y is up (yaw); the forward axis carries roll, the other horizontal axis pitch.
        return Math.abs(forward.x) > 0.5 ? new Vec3(roll, yaw, pitch) : new Vec3(pitch, yaw, roll);
    }

    /** Per normalized axis (support, longitudinal, body x, body y, body z), the order of the reserve corners. */
    double[] axes(Vec3 forward) {
        Vec3 moments = body(forward);
        return new double[] {support, longitudinal, moments.x, moments.y, moments.z};
    }
}
