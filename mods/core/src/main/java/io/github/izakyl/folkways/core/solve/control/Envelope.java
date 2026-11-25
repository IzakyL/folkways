package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.world.phys.Vec3;

/**
 * The operating-envelope settings the trim, limit and gain surveys share, and the local up axis they measure
 * against. The envelope an adapter measures for one craft (its hover and runway bounds, pad and stand sizes) stays
 * with that adapter.
 */
public final class Envelope {
    private Envelope() {
    }

    public record Settings(double safety, double clearance, double arrestHeight, double obstacleHeight,
                           double bankDegrees, double speedLimit, int horizonTicks, double reserve) {
        public static Settings defaults() {
            return new Settings(1.5, 2, 16, 15, 30, 128, 2400, 0.01);
        }

        public Settings {
            if (!java.util.stream.DoubleStream.of(safety, clearance, arrestHeight, obstacleHeight,
                    bankDegrees, speedLimit, reserve).allMatch(Double::isFinite)
                    || safety < 1 || clearance < 0 || arrestHeight <= 0 || obstacleHeight < 0
                    || bankDegrees <= 0 || bankDegrees >= 90 || speedLimit <= 0
                    || horizonTicks < 20 || reserve <= 0 || reserve >= 1) {
                throw new IllegalArgumentException("Invalid envelope settings");
            }
        }
    }

    /** World up at {@code origin}: against gravity, or +y where there is none. */
    static Vec3 up(CraftModel.Environment env, Vec3 origin) {
        Vec3 gravity = env.gravity().apply(origin);
        return gravity.lengthSqr() > 0 ? gravity.normalize().scale(-1) : new Vec3(0, 1, 0);
    }
}
