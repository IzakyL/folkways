package io.github.izakyl.folkways.core.solve.api;

/** Independent actuator travel along three axes in the same frame as the target. */
final class AxisTravel {

    private AxisTravel() {
    }

    interface Range {
        double min();
        double max();

        default double clamp(double value) {
            return Math.min(max(), Math.max(min(), value));
        }
    }

    interface Axis {
        double origin();
        double displacement();
        Range travel();

        default double extension(double coordinate) {
            return (coordinate - origin()) / displacement();
        }
    }

    record Target(Vector3 travel, boolean reachable) {
    }

    /** Computes actuator travel from a target measured in the actuators' coordinate frame. */
    public static Target solve(Axis x, Axis y, Axis z, Vector3 target) {
        if (!Double.isFinite(target.x()) || !Double.isFinite(target.y()) || !Double.isFinite(target.z())) {
            throw new IllegalArgumentException("Expected finite coordinates");
        }
        double extensionX = x.extension(target.x());
        double extensionY = y.extension(target.y());
        double extensionZ = z.extension(target.z());
        double clippedX = x.travel().clamp(extensionX);
        double clippedY = y.travel().clamp(extensionY);
        double clippedZ = z.travel().clamp(extensionZ);
        return new Target(new Vector3(clippedX, clippedY, clippedZ), extensionX == clippedX && extensionY == clippedY
            && extensionZ == clippedZ);
    }

    public static Target solve(Range x, Range y, Range z, Vector3 target) {
        if (!Double.isFinite(target.x()) || !Double.isFinite(target.y()) || !Double.isFinite(target.z())) {
            throw new IllegalArgumentException("Expected finite coordinates");
        }
        double clippedX = x.clamp(target.x());
        double clippedY = y.clamp(target.y());
        double clippedZ = z.clamp(target.z());
        return new Target(new Vector3(clippedX, clippedY, clippedZ), clippedX == target.x() && clippedY == target.y()
            && clippedZ == target.z());
    }
}
