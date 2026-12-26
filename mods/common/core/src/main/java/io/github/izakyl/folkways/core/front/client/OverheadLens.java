package io.github.izakyl.folkways.core.front.client;

/** The scale and perspective of the view from above, independent of the camera that loads the terrain. */
public final class OverheadLens {
    /** The least the camera stands off what it looks at. */
    public static final double NEAREST = 2.0D;
    static final float MIN_LENS_PITCH = 45.0F;
    private static final double MIN_FOV = 6.0D;
    private static final double HANDOFF = .55D;
    private static final double MAP = .8D;
    private static final double STEP = Math.log(1.15D);
    /** How many times wider the view grows while it flattens, before the map takes over. */
    private static final double FLATTENING = 4.0D;

    private double stretch;

    public record View(double span, double fov, double retreat, double mapAlpha) {
        public double tangent() {
            return Math.tan(Math.toRadians(fov) / 2);
        }
    }

    public record Angles(float yaw, float pitch) {
    }

    /**
     * Where the zoom bar's stretches end, as fractions of it from the nearest view: the dolly's at {@code flat}, the
     * lens's flattening at {@code map}; the map has the rest, none when there is no map.
     */
    public record Stops(double flat, double map) {
    }

    /** What stands a view at a place on the zoom bar: the camera's distance off its focus and the lens's stretch. */
    public record Setting(double distance, double stretch) {
    }

    public boolean active() {
        return stretch > 0;
    }

    public double stretch() {
        return stretch;
    }

    public void reset() {
        stretch = 0;
    }

    public static double dollyLimit(double base, double aspect, double radius) {
        // The lens takes over a quarter of the way to the handoff, so the view flattens over several notches rather
        // than snapping flat in one; at least 16 blocks of real dolly are left even on short render distances.
        return Math.min(64, Math.max(16, HANDOFF * radius / (tangent(base) * aspect) / FLATTENING));
    }

    /** Takes outward notches, returning any inward notches left over for the physical dolly. */
    public double zoom(double outward, double distance, double base, double aspect, double radius, double mapSpanLimit) {
        double wanted = stretch + outward * STEP;
        stretch = Math.max(0, Math.min(wanted, end(distance, base, aspect, radius, mapSpanLimit)));
        return Math.min(0, wanted / STEP);
    }

    /** Stretches as far as {@code target}, kept within the same bounds as the wheel's notches. */
    public void stretchTo(double target, double distance, double base, double aspect, double radius,
            double mapSpanLimit) {
        stretch = Math.max(0, Math.min(target, end(distance, base, aspect, radius, mapSpanLimit)));
    }

    /**
     * The zoom bar's stretches, each as long as the span seen grows over it in the log, as they are from the dolly's
     * limit: the dolly from the nearest view, the lens flattening, then the map fading in; the map's own zoom out past
     * that is squeezed into what is left of half the bar, or it would take up nearly all of it.
     */
    private record Lengths(double dolly, double flattening, double fade, double beyond) {
        static Lengths of(double base, double aspect, double radius, double mapSpanLimit) {
            double limit = dollyLimit(base, aspect, radius);
            double dolly = Math.log(limit / NEAREST);
            double flattening = handoff(limit, base, aspect, radius);
            if (mapSpanLimit <= 0) {
                return new Lengths(dolly, flattening, 0, 0);
            }
            double fade = Math.log(MAP / HANDOFF);
            double beyond = end(limit, base, aspect, radius, mapSpanLimit) - flattening - fade;
            return new Lengths(dolly, flattening, fade, Math.max(0, Math.min(beyond, dolly + flattening - fade)));
        }

        double total() {
            return dolly + flattening + fade + beyond;
        }

        /** Where on the bar the map is whole, and only zooms out from there on. */
        double whole() {
            return (dolly + flattening + fade) / total();
        }
    }

    /** Where the zoom bar's stretches end, for this field of view, window and render distance. */
    public static Stops stops(double base, double aspect, double radius, double mapSpanLimit) {
        Lengths lengths = Lengths.of(base, aspect, radius, mapSpanLimit);
        return new Stops(lengths.dolly() / lengths.total(),
            (lengths.dolly() + lengths.flattening()) / lengths.total());
    }

    /** Where a view {@code distance} off its focus with the lens at {@code stretch} stands on the zoom bar, 0 to 1. */
    public static double position(double distance, double stretch, double base, double aspect, double radius,
            double mapSpanLimit) {
        Lengths lengths = Lengths.of(base, aspect, radius, mapSpanLimit);
        Stops stops = stops(base, aspect, radius, mapSpanLimit);
        if (stretch <= 0) {
            double limit = dollyLimit(base, aspect, radius);
            return stops.flat() * clamp(Math.log(distance / NEAREST) / Math.log(limit / NEAREST));
        }
        double handoff = handoff(distance, base, aspect, radius);
        if (stretch <= handoff || mapSpanLimit <= 0) {
            return stops.flat() + (stops.map() - stops.flat()) * clamp(stretch / handoff);
        }
        double fade = Math.log(MAP / HANDOFF);
        double whole = lengths.whole();
        if (stretch <= handoff + fade) {
            return stops.map() + (whole - stops.map()) * (stretch - handoff) / fade;
        }
        double beyond = end(distance, base, aspect, radius, mapSpanLimit) - handoff - fade;
        return beyond <= 0 ? whole : whole + (1 - whole) * clamp((stretch - handoff - fade) / beyond);
    }

    /**
     * What stands a view at {@code position} on the zoom bar, from one now {@code distance} off its focus: the dolly
     * alone up to its limit, past it the camera held there, or where it already stands farther, and the lens stretched.
     */
    public static Setting setting(double position, double distance, double base, double aspect, double radius,
            double mapSpanLimit) {
        Lengths lengths = Lengths.of(base, aspect, radius, mapSpanLimit);
        Stops stops = stops(base, aspect, radius, mapSpanLimit);
        double limit = dollyLimit(base, aspect, radius);
        double at = clamp(position);
        if (at <= stops.flat()) {
            return new Setting(NEAREST * Math.pow(limit / NEAREST, at / stops.flat()), 0);
        }
        double physical = Math.max(distance, limit);
        double handoff = handoff(physical, base, aspect, radius);
        if (at <= stops.map() || mapSpanLimit <= 0) {
            return new Setting(physical, handoff * clamp((at - stops.flat()) / (stops.map() - stops.flat())));
        }
        double fade = Math.log(MAP / HANDOFF);
        double whole = lengths.whole();
        if (at <= whole) {
            return new Setting(physical, handoff + fade * (at - stops.map()) / (whole - stops.map()));
        }
        double beyond = end(physical, base, aspect, radius, mapSpanLimit) - handoff - fade;
        return new Setting(physical, handoff + fade + Math.max(0, beyond) * (at - whole) / (1 - whole));
    }

    private static double clamp(double fraction) {
        return Math.max(0, Math.min(1, fraction));
    }

    // How far the lens may stretch: to the handoff, or with a map on until it is whole and as far out as it zooms.
    private static double end(double distance, double base, double aspect, double radius, double mapSpanLimit) {
        double handoff = handoff(distance, base, aspect, radius);
        if (mapSpanLimit <= 0) {
            return handoff;
        }
        return Math.max(handoff + Math.log(MAP / HANDOFF), Math.log(mapSpanLimit / (distance * tangent(base))));
    }

    public View view(double distance, double base, double aspect, double radius, boolean map) {
        return calculate(stretch, distance, base, aspect, radius, map);
    }

    private static double tangent(double fov) {
        return Math.tan(Math.toRadians(fov) / 2);
    }

    private static double handoff(double distance, double base, double aspect, double radius) {
        return Math.max(1e-6, Math.log(HANDOFF * radius / (distance * tangent(base) * aspect)));
    }

    static View calculate(double stretch, double distance, double base, double aspect, double radius, boolean map) {
        double initial = distance * tangent(base);
        if (stretch <= 0) {
            return new View(initial, base, 0, 0);
        }
        double handoff = handoff(distance, base, aspect, radius);
        double end = handoff + Math.log(MAP / HANDOFF);
        double s = map ? stretch : Math.min(stretch, handoff);
        double span = initial * Math.exp(s);
        double worldStretch = Math.min(s, end);
        // Narrowed evenly in degrees: in tangents a wide field of view would fall most of the way in the first notches.
        double fov = Math.max(MIN_FOV, base + (MIN_FOV - base) * Math.min(1, worldStretch / handoff));
        double half = tangent(fov);
        double retreat = initial * Math.exp(worldStretch) / half - distance;
        double t = map ? Math.max(0, Math.min(1, (span * aspect / radius - HANDOFF) / (MAP - HANDOFF))) : 0;
        return new View(span, fov, retreat, t * t * (3 - 2 * t));
    }

    /** Screen-space vertical offsets of unit steps in the three world axes. */
    public static Angles angles(double dx, double dy, double dz) {
        return new Angles((float) Math.toDegrees(Math.atan2(dx, -dz)),
            (float) Math.toDegrees(Math.atan2(Math.hypot(dx, dz), Math.abs(dy))));
    }
}
