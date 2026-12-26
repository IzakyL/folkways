package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.front.client.Overhead;
import java.util.Optional;
import java.util.function.UnaryOperator;
import io.github.izakyl.folkways.core.front.client.OverheadProjection;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The inverse of Core's overhead pointer ray, in GUI pixels rather than world X/Z. */
final class CombatProjection {
    record Pixel(double x, double y, double depth) {
    }

    record Rect(double left, double top, double right, double bottom) {
        static Rect between(double x1, double y1, double x2, double y2) {
            return new Rect(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2));
        }

        boolean contains(double x, double y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }

        boolean intersects(Rect other) {
            return right >= other.left && left <= other.right && bottom >= other.top && top <= other.bottom;
        }

        double centerX() {
            return (left + right) / 2;
        }

        double centerY() {
            return (top + bottom) / 2;
        }
    }

    private final OverheadProjection projection;
    private final double halfWidth;
    private final double halfHeight;

    CombatProjection(Minecraft minecraft) {
        projection = Overhead.projection(minecraft);
        halfWidth = minecraft.getWindow().getGuiScaledWidth() / 2.0;
        halfHeight = minecraft.getWindow().getGuiScaledHeight() / 2.0;
    }

    Optional<Pixel> point(Vec3 world) {
        return projection.point(world).map(pixel -> new Pixel(pixel.x(), pixel.y(), pixel.depth()));
    }

    Optional<Rect> bounds(AABB box) {
        return bounds(box, UnaryOperator.identity());
    }

    Optional<Rect> bounds(AABB box, UnaryOperator<Vec3> toWorld) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            Vec3 local = new Vec3((corner & 1) == 0 ? box.minX : box.maxX,
                (corner & 2) == 0 ? box.minY : box.maxY, (corner & 4) == 0 ? box.minZ : box.maxZ);
            Optional<Pixel> pixel = point(toWorld.apply(local));
            // A box crossing the camera plane must not become a screen-filling selection target.
            if (pixel.isEmpty()) {
                return Optional.empty();
            }
            minX = Math.min(minX, pixel.get().x());
            minY = Math.min(minY, pixel.get().y());
            maxX = Math.max(maxX, pixel.get().x());
            maxY = Math.max(maxY, pixel.get().y());
        }
        Rect bounds = new Rect(minX, minY, maxX, maxY);
        return bounds.intersects(new Rect(0, 0, halfWidth * 2, halfHeight * 2))
            ? Optional.of(bounds)
            : Optional.empty();
    }
}
