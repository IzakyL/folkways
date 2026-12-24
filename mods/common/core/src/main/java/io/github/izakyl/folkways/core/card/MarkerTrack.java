package io.github.izakyl.folkways.core.card;

import net.minecraft.world.phys.Vec3;

/** Server ticks measure velocity. Local milliseconds advance the marker between arrivals. */
public final class MarkerTrack {
    private static final double TICK_MS = 50;
    private static final double CORRECTION_MS = 100;
    private static final long MAX_PREDICTION_MS = 125;
    private static final double MAX_STEP = 4;

    private Vec3 point;
    private long tick;
    private long receivedAt;
    private Vec3 velocity = Vec3.ZERO;
    private Vec3 correction = Vec3.ZERO;

    public void sample(Vec3 next, long serverTick, long nowMillis) {
        if (point != null && serverTick <= tick) {
            return;
        }

        if (point == null || point.distanceToSqr(next) > MAX_STEP * MAX_STEP) {
            // A new target has no motion in common with the previous one.
            velocity = Vec3.ZERO;
            correction = Vec3.ZERO;
        } else {
            correction = position(nowMillis).subtract(next);
            long ticks = serverTick - tick;
            // After a long silence the previous sample predates the start of motion.
            velocity = ticks > 4 ? Vec3.ZERO : next.subtract(point).scale(1 / (ticks * TICK_MS));
        }
        point = next;
        tick = serverTick;
        receivedAt = nowMillis;
    }

    public Vec3 position(long nowMillis) {
        long elapsed = Math.max(0, nowMillis - receivedAt);
        double remaining = Math.max(0, 1 - elapsed / CORRECTION_MS);
        return point.add(velocity.scale(Math.min(elapsed, MAX_PREDICTION_MS)))
            .add(correction.scale(remaining));
    }
}
