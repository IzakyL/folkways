package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * Witnessed reserved trims (sparse points from the envelope survey) plus the structured zero-torque trim grid
 * over the full translational demand. The grid, when present, is the smooth reference; the points remain the
 * certification witnesses and the fallback outside the grid.
 */
record TrimMap(List<Point> points, double reserve, TrimGrid grid) {
    /** A cooperative search that ends in an admitted witness or null. */
    interface Probe {
        boolean step();

        Point result();
    }

    TrimMap(List<Point> points, double reserve) {
        this(points, reserve, null);
    }

    TrimMap {
        points = List.copyOf(points);
        if (!Double.isFinite(reserve) || reserve <= 0 || reserve >= 1) {
            throw new IllegalArgumentException("Invalid trim-map reserve");
        }
    }

    @Override
    public String toString() {
        return "trimMap[points=" + points.size() + ",reserve=" + reserve + (grid == null ? "" : "," + grid) + "]";
    }

    TrimMap grid(TrimGrid value) {
        return new TrimMap(points, reserve, value);
    }

    TrimMap add(Point point) {
        var next = new ArrayList<>(points);
        next.add(point);
        return new TrimMap(next, reserve, grid);
    }

    record Point(double speed, double verticalSpeed, double lateralAcceleration, Quaterniond orientation,
                 double[] fractions, double capacity) {
        Point {
            orientation = new Quaterniond(orientation);
            fractions = fractions.clone();
            if (!Double.isFinite(speed) || speed < 0 || !Double.isFinite(verticalSpeed)
                    || !Double.isFinite(lateralAcceleration) || !Double.isFinite(capacity) || capacity <= 0
                    || !Double.isFinite(orientation.lengthSquared())
                        || Math.abs(orientation.lengthSquared() - 1) > 1.0e-6
                    || java.util.Arrays.stream(fractions).anyMatch(value -> !Double.isFinite(value) || value < 0
                        || value > 1)) {
                throw new IllegalArgumentException("Invalid trim-map point");
            }
        }

        @Override
        public Quaterniond orientation() {
            return new Quaterniond(orientation);
        }

        @Override
        public double[] fractions() {
            return fractions.clone();
        }
    }

    Point nearest(double speed, double verticalSpeed, double lateralAcceleration) {
        return points.stream().min(Comparator.comparingDouble(point -> square(point.speed - speed)
            + square(point.verticalSpeed - verticalSpeed) + square(point.lateralAcceleration - lateralAcceleration)))
            .orElse(null);
    }

    /**
     * Steady trim at zero longitudinal acceleration. Inside the grid this is the C2 grid interpolant; elsewhere
     * (or without a grid) inverse-distance weighting of the witnessed points.
     */
    Point interpolate(double speed, double verticalSpeed, double lateralAcceleration) {
        if (grid != null) {
            var sample = grid.sample(speed, verticalSpeed, lateralAcceleration, 0);
            if (sample != null && sample.inside() && sample.complete() && sample.headroom() > 0) {
                return new Point(Math.max(0, speed), verticalSpeed, lateralAcceleration,
                    sample.orientation(grid.forward()), sample.fractions(), sample.headroom());
            }
        }
        var neighbors = points.stream().sorted(Comparator.comparingDouble(point -> square(point.speed - speed)
            + square(point.verticalSpeed - verticalSpeed) + square(point.lateralAcceleration - lateralAcceleration)))
            .limit(8).toList();
        if (neighbors.isEmpty()) {
            return null;
        }
        double total = 0;
        double[] fractions = new double[neighbors.getFirst().fractions.length];
        double capacity = Double.POSITIVE_INFINITY;
        Quaterniond orientation = null;
        for (var point : neighbors) {
            double distance = square(point.speed - speed) + square(point.verticalSpeed - verticalSpeed)
                + square(point.lateralAcceleration - lateralAcceleration);
            if (distance < 1.0e-12) {
                return point;
            }
            double weight = 1 / distance;
            orientation = orientation == null ? point.orientation() : orientation.nlerp(point.orientation(),
                weight / (total + weight));
            for (int control = 0; control < fractions.length; control++) {
                fractions[control] += weight * point.fractions[control];
            }
            capacity = Math.min(capacity, point.capacity);
            total += weight;
        }
        for (int control = 0; control < fractions.length; control++) {
            fractions[control] /= total;
        }
        return new Point(speed, verticalSpeed, lateralAcceleration, orientation, fractions, capacity);
    }

    private static double square(double value) {
        return value * value;
    }

    /** One force-hull construction work item, pose trial or reserve corner per call. */
    static final class Search implements Probe {
        private final CraftModel model;
        private final CraftModel.Environment environment;
        private final Envelope.Settings settings;
        private final Vec3 origin;
        private final double speed;
        private final double vertical;
        private final double lateral;
        private final Vec3 force;
        private final Vec3 torque;
        private final CraftModel.State state;
        private int trial;
        private Trim.Build build;
        private Trim hull;
        private Trim.Fit nominal;
        private Trim.FitSearch fitSearch;
        private boolean fittingNominal;
        private Quaterniond orientation;
        private int corner;
        private double capacity;
        private double lower;
        private double upper = 1;
        private int refinement;
        private double pitch;
        private double roll;
        private boolean done;
        private Correction correction;
        private Point result;
        private boolean admission;

        Search(CraftModel model, CraftModel.Environment environment, Envelope.Settings settings,
               Vec3 origin, double speed, double vertical, double lateral) {
            this(model, environment, settings, origin, speed, vertical, lateral, 0, 0);
        }

        /**
         * A momentary state: the same steady flight condition plus a commanded longitudinal and vertical
         * acceleration. Forces at a given attitude and speed do not depend on acceleration, so the trim
         * that supplies m*(a-g)+drag is exactly the instantaneous maneuver authority at that state.
         */
        Search(CraftModel model, CraftModel.Environment environment, Envelope.Settings settings,
               Vec3 origin, double speed, double vertical, double lateral, double longitudinalAcceleration,
               double verticalAcceleration) {
            this.model = model;
            this.environment = environment;
            this.settings = settings;
            this.origin = origin;
            this.speed = speed;
            this.vertical = vertical;
            this.lateral = lateral;
            Vec3 velocity = model.forward().scale(speed).add(0, vertical, 0);
            Vec3 right = model.forward().cross(new Vec3(0, 1, 0));
            force = environment.gravity().apply(origin).scale(-model.mass())
                .add(velocity.scale(model.mass() * environment.approximateDrag()))
                .add(right.scale(model.mass() * lateral))
                .add(model.forward().scale(model.mass() * longitudinalAcceleration))
                .add(0, model.mass() * verticalAcceleration, 0);
            double angularSpeed = speed <= 0 ? 0 : -lateral / speed;
            state = new CraftModel.State(origin, new Quaterniond(), velocity, new Vec3(0, angularSpeed, 0));
            Vec3 momentum = CraftModel.vector(model.inertia()
                .transform(CraftModel.joml(state.angularVelocity())));
            torque = state.angularVelocity().cross(momentum).add(momentum.scale(environment.approximateDrag()));
            capacity = settings.reserve();
            roll = Math.atan2(lateral, environment.gravity().apply(origin).length());
        }

        /** Stop at the first attitude that withholds the configured reserve; do not refine its capacity. */
        Search admission() {
            admission = true;
            return this;
        }

        @Override
        public boolean step() {
            if (done) {
                return true;
            }
            if (correction != null) {
                if (!correction.step()) {
                    return false;
                }
                boolean valid = correction.residual() <= Trim.ACCURACY * Trim.ACCURACY;
                if (valid) {
                    orientation = correction.result();
                    pitch = pitch(model, orientation);
                    roll = roll(model, orientation);
                    build = new Trim.Build(model, new CraftModel.State(origin, orientation,
                        state.velocity(), state.angularVelocity()), environment);
                    hull = null;
                } else {
                    nextPose();
                }
                correction = null;
                return false;
            }
            if (build == null) {
                // Thirteen bounded seed attitudes; Newton correction resolves between the seeds.
                if (trial > 12) {
                    done = true;
                    return true;
                }
                pitch = Math.toRadians(settings.bankDegrees()) * ((trial + 1) / 2) / 6
                    * (trial % 2 == 0 ? -1 : 1);
                orientation = Trim.orientation(model, pitch, roll);
                var body = new CraftModel.State(origin, orientation, state.velocity(), state.angularVelocity());
                build = new Trim.Build(model, body, environment);
                return false;
            }
            if (hull == null) {
                if (!build.step()) {
                    return false;
                }
                hull = build.result();
                fitSearch = hull.search(force, torque, null);
                fittingNominal = true;
                return false;
            }
            if (fitSearch != null) {
                if (!fitSearch.step()) {
                    return false;
                }
                var fit = fitSearch.result();
                fitSearch = null;
                boolean valid = fit.residual() <= Trim.ACCURACY * Trim.ACCURACY;
                if (fittingNominal) {
                    nominal = fit;
                    if (!valid) {
                        correctNominal();
                    }
                    return false;
                }
                // Every reserve corner must fit this same nominal attitude. Moving the aircraft
                // independently for each corner would measure a union of trims, not simultaneous authority.
                return finishCorner(valid);
            }
            double weight = model.mass() * environment.gravity().apply(origin).length();
            double length = Math.max(1, model.size().length() / 2);
            Vec3 forward = model.forward();
            // Support is corrected along the banked lift normal of this attitude (pitch removed). A banked
            // airframe changes lift along its own normal; a world-vertical correction at fixed bank would
            // demand side force, and balloons or tilted rotors make the bank differ from atan(a/g).
            Vec3 lift = CraftModel.vector(new Quaterniond(orientation).transform(CraftModel.joml(
                Envelope.up(environment, origin))));
            Vec3 up = lift.subtract(forward.scale(lift.dot(forward))).normalize();
            Vec3 target = force.add(up.scale(sign(corner, 0) * Math.max(weight, Math.abs(force.dot(up))) * capacity))
                .add(forward.scale(sign(corner, 1) * Math.max(weight, Math.abs(force.dot(forward))) * capacity));
            Vec3 moment = torque.add(sign(corner, 2) * Math.max(weight * length, Math.abs(torque.x)) * capacity,
                sign(corner, 3) * Math.max(weight * length, Math.abs(torque.y)) * capacity,
                sign(corner, 4) * Math.max(weight * length, Math.abs(torque.z)) * capacity);
            fitSearch = hull.search(target, moment, nominal.fractions());
            fittingNominal = false;
            return false;
        }

        private void correctNominal() {
            correction = new Correction(model, state, environment, force, torque, orientation,
                Math.toRadians(settings.bankDegrees()));
        }

        private boolean finishCorner(boolean valid) {
            if (!valid) {
                if (lower == 0 && capacity == settings.reserve()) {
                    nextPose();
                    return false;
                }
                upper = capacity;
                corner = 0;
            } else if (++corner == 32) {
                lower = capacity;
                result = new Point(speed, vertical, lateral, orientation, nominal.fractions(), lower);
                corner = 0;
                if (admission) {
                    done = true;
                    return true;
                }
            } else {
                return false;
            }
            // This is capacity measurement of a physical state, never a controller-constant search.
            if (++refinement >= Math.ceil(Math.log(1 / Trim.ACCURACY) / Math.log(2))
                    || upper - lower <= Trim.ACCURACY) {
                done = true;
            } else {
                capacity = (lower + upper) / 2;
            }
            return done;
        }

        private void nextPose() {
            trial++;
            correction = null;
            build = null;
            hull = null;
            nominal = null;
            fitSearch = null;
            corner = 0;
            refinement = 0;
            lower = 0;
            upper = 1;
            capacity = settings.reserve();
        }

        @Override
        public Point result() {
            if (!done) {
                throw new IllegalStateException("Trim state search is incomplete");
            }
            return result;
        }
    }

    static double pitch(CraftModel model, Quaterniond orientation) {
        return Math.asin(Math.clamp(CraftModel.vector(new Quaterniond(orientation)
            .transform(CraftModel.joml(model.forward()))).y, -1, 1));
    }

    static double roll(CraftModel model, Quaterniond orientation) {
        Vec3 up = CraftModel.vector(new Quaterniond(orientation).transform(CraftModel.joml(new Vec3(0, 1, 0))));
        Vec3 forward = CraftModel.vector(new Quaterniond(orientation)
            .transform(CraftModel.joml(model.forward())));
        Vec3 right = forward.multiply(1, 0, 1).normalize().cross(new Vec3(0, 1, 0));
        double cosine = Math.sqrt(Math.max(0, 1 - forward.y * forward.y));
        return Math.atan2(up.dot(right), up.y / Math.max(1.0e-12, cosine));
    }

    private static int sign(int corner, int axis) {
        return (corner & (1 << axis)) == 0 ? -1 : 1;
    }

    static final class Calculation {
        private final CraftModel model;
        private final CraftModel.Environment environment;
        private final Envelope.Settings settings;
        private final Vec3 origin;
        private final List<Point> points = new ArrayList<>();
        private Search search;
        private int sample;
        private boolean done;

        Calculation(CraftModel model, Vec3 origin, CraftModel.Environment environment,
                    Envelope.Settings settings) {
            this.model = model;
            this.environment = environment;
            this.settings = settings;
            this.origin = origin;
        }

        boolean step() {
            if (done) {
                return true;
            }
            if (search == null) {
                if (sample > Math.ceil(settings.speedLimit() * 2)) {
                    done = true;
                    return true;
                }
                search = new Search(model, environment, settings, origin, sample++ / 2.0, 0, 0);
            }
            if (search.step()) {
                if (search.result() != null) {
                    points.add(search.result());
                }
                search = null;
            }
            return false;
        }

        TrimMap result() {
            if (!done) {
                throw new IllegalStateException("Trim map is incomplete");
            }
            return new TrimMap(points, settings.reserve());
        }
    }

    /**
     * Survey-time Newton correction of a seed attitude (heading-relative pitch and roll) toward one that fits a
     * steady wrench: per iteration a hull at the attitude and two finite-difference hulls. A work item evaluates
     * at most one model part. Flight control never searches attitudes; it reads the surveyed trims.
     */
    static final class Correction {
        private static final double EPSILON = 1.0e-3;
        private final CraftModel model;
        private final CraftModel.State state;
        private final CraftModel.Environment environment;
        private final Vec3 force;
        private final Vec3 moment;
        private final double bankLimit;
        private double pitch;
        private double roll;
        private int iteration;
        private int probe;
        private Trim.Build build;
        private Trim readyHull;
        private Trim.FitSearch pendingFit;
        private Trim.Fit fit;
        private double[] residual;
        private double[] pitchDerivative;
        private Quaterniond best;
        private double bestCost = Double.POSITIVE_INFINITY;
        private boolean done;

        Correction(CraftModel model, CraftModel.State state, CraftModel.Environment environment,
                   Vec3 force, Vec3 moment, Quaterniond seed, double bankLimit) {
            this.model = model;
            this.state = state;
            this.environment = environment;
            this.force = force;
            this.moment = moment;
            this.bankLimit = bankLimit;
            pitch = pitch(model, seed);
            roll = roll(model, seed);
            best = new Quaterniond(seed);
        }

        boolean step() {
            if (done) {
                return true;
            }
            if (build == null && readyHull == null) {
                var rotation = Trim.orientation(model, pitch + (probe == 1 ? EPSILON : 0),
                    roll + (probe == 2 ? EPSILON : 0));
                build = new Trim.Build(model, new CraftModel.State(state.position(), rotation,
                    state.velocity(), state.angularVelocity()), environment);
                return false;
            }
            if (readyHull == null) {
                if (!build.step()) {
                    return false;
                }
                readyHull = build.result();
                build = null;
                if (probe == 0) {
                    pendingFit = readyHull.search(force, moment, null);
                }
                return false;
            }
            if (pendingFit != null) {
                if (!pendingFit.step()) {
                    return false;
                }
                fit = pendingFit.result();
                pendingFit = null;
            }
            var hull = readyHull;
            readyHull = null;
            if (probe == 0) {
                residual = hull.error(force, moment, fit.fractions());
                if (fit.residual() < bestCost) {
                    bestCost = fit.residual();
                    best = Trim.orientation(model, pitch, roll);
                }
                if (bestCost <= Trim.ACCURACY * Trim.ACCURACY || ++iteration == 12) {
                    done = true;
                    return true;
                }
                probe = 1;
                return false;
            }
            double[] derivative = hull.error(force, moment, fit.fractions());
            for (int axis = 0; axis < 6; axis++) {
                derivative[axis] = (derivative[axis] - residual[axis]) / EPSILON;
            }
            if (probe == 1) {
                pitchDerivative = derivative;
                probe = 2;
                return false;
            }
            double pitchDelta = correction(pitchDerivative, residual);
            for (int axis = 0; axis < 6; axis++) {
                residual[axis] += pitchDerivative[axis] * pitchDelta;
            }
            double rollDelta = correction(derivative, residual);
            double nextPitch = Math.clamp(pitch + pitchDelta, -bankLimit, bankLimit);
            double nextRoll = Math.clamp(roll + rollDelta, -bankLimit, bankLimit);
            if (Math.abs(nextPitch - pitch) + Math.abs(nextRoll - roll) <= Trim.ACCURACY) {
                done = true;
            }
            pitch = nextPitch;
            roll = nextRoll;
            probe = 0;
            return false;
        }

        private static double correction(double[] derivative, double[] residual) {
            double dot = 0;
            double norm = 0;
            for (int axis = 0; axis < 6; axis++) {
                dot += derivative[axis] * residual[axis];
                norm += derivative[axis] * derivative[axis];
            }
            return norm < 1.0e-20 ? 0 : -dot / norm;
        }

        double residual() {
            return bestCost;
        }

        Quaterniond result() {
            if (!done) {
                throw new IllegalStateException("Attitude correction is incomplete");
            }
            return new Quaterniond(best);
        }
    }
}
