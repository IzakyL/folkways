package io.github.izakyl.folkways.core.front.client;

import java.util.Optional;
import net.minecraft.world.phys.Vec3;

/** The displayed view's forward and inverse transforms, in GUI pixels. */
public interface OverheadProjection {
    record Pixel(double x, double y, double depth) {
    }

    Optional<Pixel> point(Vec3 world);

    Overhead.Ray ray(double x, double y);

    /** A map projects along parallel lines; invert at two heights to recover the line through a pixel. */
    interface Map extends OverheadProjection {
        Vec3 worldAt(double x, double y, double height);

        double top();

        @Override
        default Overhead.Ray ray(double x, double y) {
            Vec3 from = worldAt(x, y, top());
            Vec3 below = worldAt(x, y, top() - 1);
            return new Overhead.Ray(from, below.subtract(from).normalize());
        }
    }

    record Perspective(Vec3 origin, Vec3 look, Vec3 left, Vec3 up, double halfWidth, double halfHeight,
                       double scaleX, double scaleY, double retreat) implements OverheadProjection {
        @Override
        public Optional<Pixel> point(Vec3 world) {
            Vec3 relative = world.subtract(origin);
            double depth = relative.dot(look);
            if (depth <= .05) {
                return Optional.empty();
            }
            return Optional.of(new Pixel(halfWidth - relative.dot(left) * scaleX / depth,
                halfHeight - relative.dot(up) * scaleY / depth, depth));
        }

        @Override
        public Overhead.Ray ray(double x, double y) {
            Vec3 direction = look.add(left.scale((halfWidth - x) / scaleX))
                .add(up.scale((halfHeight - y) / scaleY)).normalize();
            // Trim along the ray, not the camera axis: leave the focus plane within reach even at the corners.
            double skip = Math.max(0, retreat / direction.dot(look) - 256);
            return new Overhead.Ray(origin.add(direction.scale(skip)), direction);
        }
    }
}
