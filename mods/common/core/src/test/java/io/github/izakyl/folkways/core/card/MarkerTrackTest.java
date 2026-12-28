package io.github.izakyl.folkways.core.card;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public final class MarkerTrackTest {
    private final MarkerTrack track = new MarkerTrack();

    @Test
    public void followsSteadyMotionBetweenSamplesDespiteUnevenArrivalTimes() {
        track.sample(Vec3.ZERO, 40, 0);
        track.sample(new Vec3(1, 0, 0), 42, 105);
        track.sample(new Vec3(2, 0, 0), 44, 200);
        for (int ms = 200; ms < 300; ms += 10) {
            assertEquals(ms / 100.0, track.position(ms).x, 0.11);
        }
    }

    @Test
    public void stopEasesBackFromAtMostOneSampleOfOvershoot() {
        track.sample(Vec3.ZERO, 0, 0);
        track.sample(new Vec3(0, -1, 0), 2, 100);
        Vec3 stop = new Vec3(0, -2, 0);
        track.sample(stop, 4, 200);
        for (int ms = 200; ms <= 300; ms += 10) {
            assertTrue(track.position(ms).distanceTo(stop) <= 1);
        }
        Vec3 before = track.position(300);
        track.sample(stop, 6, 300);
        assertEquals(before, track.position(300));
        assertEquals(-2.5, track.position(350).y, 1e-6);
        assertEquals(stop, track.position(400));
    }

    @Test
    public void retargetingDiscardsTheOldVelocity() {
        track.sample(Vec3.ZERO, 0, 0);
        track.sample(new Vec3(1, 0, 0), 2, 100);
        Vec3 target = new Vec3(50, 1, 9);
        track.sample(target, 4, 200);
        assertEquals(target, track.position(250));
        assertEquals(target, track.position(500));
    }

    @Test
    public void missingSampleBoundsPrediction() {
        track.sample(Vec3.ZERO, 0, 0);
        track.sample(new Vec3(1, 0, 0), 2, 100);
        assertTrue(track.position(250).x > 2);
        assertTrue(track.position(10000).x <= 2.5);
        assertEquals(track.position(250), track.position(10000));
    }
}
