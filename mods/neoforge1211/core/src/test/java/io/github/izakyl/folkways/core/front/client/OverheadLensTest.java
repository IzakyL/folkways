package io.github.izakyl.folkways.core.front.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class OverheadLensTest {
    private static final double BASE = 70;
    private static final double DISTANCE = 64;
    private static final double ASPECT = 16.0 / 9;
    private static final double RADIUS = 256;
    private static final double HANDOFF = Math.log(.55 * RADIUS /
        (DISTANCE * Math.tan(Math.toRadians(BASE) / 2) * ASPECT));

    private OverheadLens.View view(double stretch, boolean map) {
        return OverheadLens.calculate(stretch, DISTANCE, BASE, ASPECT, RADIUS, map);
    }

    @Test
    public void ordinaryPerspective() {
        assertEquals(0, view(0, true).retreat(), 0);
        assertEquals(BASE, view(0, true).fov(), 0);
    }

    @Test
    public void spanIncreasesAndWorldStopsAtFullMap() {
        double previous = view(0, true).span();
        for (double s = .1; s < 3; s += .1) {
            double span = view(s, true).span();
            assertTrue(span > previous);
            previous = span;
        }
        assertEquals(1, view(2, true).mapAlpha(), 0);
        assertEquals(view(2, true).retreat(), view(3, true).retreat(), 0);
        assertEquals(view(2, true).fov(), view(3, true).fov(), 0);
    }

    @Test
    public void mapProjectionAndRayAgreeBeyondWorldHandoff() {
        Vec3 world = new Vec3(40.5, 64.5, -23.5);
        for (double stretch : new double[] {HANDOFF + Math.log(.8 / .55) + .01, 2, 3, 8}) {
            var view = view(stretch, true);
            assertEquals(1, view.mapAlpha(), 0);
            double zoom = 360 / (2 * view.span());
            // A parallel, oblique map with an independent zoom, as supplied by the backdrop API.
            OverheadProjection.Map map = new OverheadProjection.Map() {
                @Override
                public Optional<OverheadProjection.Pixel> point(Vec3 at) {
                    return Optional.of(new OverheadProjection.Pixel(320 + at.x * zoom,
                        180 + (.8 * at.z - .6 * at.y) * zoom, top() - at.y));
                }

                @Override
                public Vec3 worldAt(double x, double y, double height) {
                    return new Vec3((x - 320) / zoom, height, ((y - 180) / zoom + .6 * height) / .8);
                }

                @Override
                public double top() {
                    return 320;
                }
            };
            var pixel = map.point(world).orElseThrow();
            var ray = map.ray(pixel.x(), pixel.y());
            double distance = (world.y - ray.origin().y) / ray.direction().y;
            assertTrue(distance > 0 && distance < 512);
            assertEquals(0, world.distanceTo(ray.origin().add(ray.direction().scale(distance))), 1e-7);
        }
    }

    @Test
    public void tabletopCornerRayReachesFocusPlane() {
        var view = view(HANDOFF, false);
        double retreat = 20000;
        var projection = new OverheadProjection.Perspective(new Vec3(0, 0, -retreat), new Vec3(0, 0, 1),
            new Vec3(1, 0, 0), new Vec3(0, 1, 0), 320, 180,
            320 / (view.tangent() * ASPECT), 180 / view.tangent(), retreat);
        var ray = projection.ray(0, 0);
        double distance = (DISTANCE - ray.origin().z) / ray.direction().z;
        assertTrue(distance > 0 && distance < 512);
        var pixel = projection.point(ray.origin().add(ray.direction().scale(distance))).orElseThrow();
        assertEquals(0, pixel.x(), 1e-7);
        assertEquals(0, pixel.y(), 1e-7);
    }

    @Test
    public void handoffReachesSixDegrees() {
        assertEquals(6, view(HANDOFF, true).fov(), 1e-9);
        assertEquals(0, view(HANDOFF, true).mapAlpha(), 1e-9);
        assertEquals(view(HANDOFF, false).span(), view(HANDOFF + 1, false).span(), 0);
    }

    @Test
    public void recoversMapAngles() {
        for (int yaw : new int[] {-90, 0, 90, 180}) {
            for (int pitch : new int[] {50, 60}) {
                double horizontal = Math.sin(Math.toRadians(pitch));
                var angles = OverheadLens.angles(horizontal * Math.sin(Math.toRadians(yaw)),
                    -Math.cos(Math.toRadians(pitch)), -horizontal * Math.cos(Math.toRadians(yaw)));
                assertEquals(yaw, angles.yaw(), 1e-5);
                assertEquals(pitch, angles.pitch(), 1e-5);
            }
        }
    }

    @Test
    public void flattensOverSeveralNotches() {
        // A ten-chunk render distance: the lens starts at the dolly limit and must not snap flat in one notch.
        double radius = 160;
        double distance = OverheadLens.dollyLimit(BASE, ASPECT, radius);
        double step = Math.log(1.15);
        double previous = BASE;
        int notches = 0;
        for (double s = step; ; s += step) {
            double fov = OverheadLens.calculate(s, distance, BASE, ASPECT, radius, true).fov();
            assertTrue("the field of view narrows by at most 12 degrees a notch", previous - fov <= 12);
            previous = fov;
            notches++;
            if (fov <= 6 + 1e-9) {
                break;
            }
        }
        assertTrue("flattening takes at least six notches, took " + notches, notches >= 6);
    }

    @Test
    public void zoomBarRoundTrips() {
        double radius = 160;
        double limit = OverheadLens.dollyLimit(BASE, ASPECT, radius);
        for (double mapSpan : new double[] {0, 2000, 1e7}) {
            var stops = OverheadLens.stops(BASE, ASPECT, radius, mapSpan);
            assertTrue(0 < stops.flat() && stops.flat() < stops.map() && stops.map() <= 1);
            assertEquals(mapSpan == 0, stops.map() == 1);
            assertTrue("the map's zoom out is squeezed into half the bar at most", 1 - stops.map() <= .5 + 1e-9);
            double previous = -1;
            for (double at = 0; at <= 1 + 1e-9; at += .05) {
                var setting = OverheadLens.setting(at, limit, BASE, ASPECT, radius, mapSpan);
                double back = OverheadLens.position(setting.distance(), setting.stretch(), BASE, ASPECT, radius,
                    mapSpan);
                assertEquals(Math.min(at, 1), back, 1e-9);
                double span = OverheadLens.calculate(setting.stretch(), setting.distance(), BASE, ASPECT, radius,
                    mapSpan > 0).span();
                assertTrue("the span seen grows down the bar", span > previous - 1e-9);
                previous = span;
            }
        }
    }

    @Test
    public void zoomBarEnds() {
        double radius = 160;
        double limit = OverheadLens.dollyLimit(BASE, ASPECT, radius);
        var nearest = OverheadLens.setting(0, limit, BASE, ASPECT, radius, 2000);
        assertEquals(OverheadLens.NEAREST, nearest.distance(), 1e-9);
        assertEquals(0, nearest.stretch(), 0);
        var flat = OverheadLens.stops(BASE, ASPECT, radius, 2000);
        var handoff = OverheadLens.setting(flat.map(), limit, BASE, ASPECT, radius, 2000);
        assertEquals(6, OverheadLens.calculate(handoff.stretch(), limit, BASE, ASPECT, radius, true).fov(), 1e-9);
        var farthest = OverheadLens.setting(1, limit, BASE, ASPECT, radius, 2000);
        assertEquals(1, OverheadLens.calculate(farthest.stretch(), limit, BASE, ASPECT, radius, true).mapAlpha(), 0);
        // Without a map the far end is where the view has flattened, and no farther.
        var flattened = OverheadLens.setting(1, limit, BASE, ASPECT, radius, 0);
        assertEquals(0, OverheadLens.calculate(flattened.stretch(), limit, BASE, ASPECT, radius, false).mapAlpha(), 0);
        // A camera already farther than the limit is held where it is while the lens stretches.
        assertEquals(limit + 10, OverheadLens.setting(.9, limit + 10, BASE, ASPECT, radius, 2000).distance(), 0);
    }
}
