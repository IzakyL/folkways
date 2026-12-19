package io.github.izakyl.folkways.core.solve.api;

import java.util.List;
import net.minecraft.world.phys.Vec3;

import static io.github.izakyl.folkways.core.solve.api.SolverVectors.game;
import static io.github.izakyl.folkways.core.solve.api.SolverVectors.vector;
import static io.github.izakyl.folkways.core.solve.api.JointSolver.finite;
import static io.github.izakyl.folkways.core.solve.api.JointSolver.required;

/** Serial inverse kinematics in a shared reference frame. Values are relative to the reference pose. */
public final class Chains {

    private Chains() {
    }

    private static final Vec3 X = new Vec3(1, 0, 0);

    public sealed interface Joint permits Revolute, Prismatic {
        Vec3 axis();

        /** Null denotes unlimited travel. */
        Kinematics.Range limits();

        default double clamp(double value) {
            return limits() == null ? value : limits().clamp(value);
        }
    }

    /** Angle and limits are in radians about the right-handed reference axis. */
    public record Revolute(Vec3 pivot, Vec3 axis, Kinematics.Range limits) implements Joint {
        public Revolute {
            finite(vector(pivot));
            axis = unit(axis);
        }
    }

    /** Travel and limits are in blocks along the reference axis. */
    public record Prismatic(Vec3 axis, Kinematics.Range limits) implements Joint {
        public Prismatic {
            axis = unit(axis);
        }
    }

    public record Chain(List<Joint> joints, Vec3 tip, Vec3 tipAxis) {
        public Chain {
            required(joints);
            joints.forEach(JointSolver::required);
            joints = List.copyOf(joints);
            finite(vector(tip));
            tipAxis = unit(tipAxis);
        }

        public Chain(List<Joint> joints, Vec3 tip) {
            this(joints, tip, X);
        }
    }

    /** Tolerance applies to position distance and, if requested, the distance between unit directions. */
    public record Options(int iterations, double tolerance, Vec3 direction, double directionWeight) {
        public static final Options DEFAULT = new Options(144, 1e-4, null, 1);

        public Options {
            finite(tolerance);
            finite(directionWeight);
            if (iterations < 1 || iterations > 1024 || tolerance <= 0 || directionWeight <= 0) {
                throw new IllegalArgumentException("Invalid solve options");
            }
            if (direction != null) {
                direction = unit(direction);
            }
        }
    }

    public record Pose(Vec3 tip, Vec3 direction) {
    }

    /** {@code iterations} counts the refinement steps taken, for callers that budget the work. */
    public record Solution(List<Double> values, boolean reached, double residual, int iterations) {
    }

    public record Sample(double control, Vec3 position) {
        public Sample {
            finite(control);
            finite(vector(position));
        }
    }

    /**
     * Conversion is value = (control - zero) * perUnit. The lowest sampled control defines the reference
     * pose since a sweep alone cannot identify an absolute angle or travel origin. Residual is RMS distance.
     */
    public record Fit(Joint joint, double perUnit, double zero, Vec3 reference, double residual) {
    }

    /** Evaluates the supplied values without clamping. */
    public static Pose forward(Chain chain, List<Double> values) {
        var pose = JointSolver.forward(geometry(chain), values);
        return new Pose(game(pose.tip()), game(pose.direction()));
    }

    /** Solves with damped least squares and returns the best pose found within the iteration budget. */
    public static Solution solve(Chain chain, Vec3 target, List<Double> start, Options options) {
        required(options);
        var settings = new JointSolver.Options(options.iterations, options.tolerance,
            options.direction == null ? null : vector(options.direction), options.directionWeight);
        var result = JointSolver.solve(geometry(chain), vector(target), start, settings);
        return new Solution(result.values(), result.reached(), result.residual(), result.iterations());
    }

    /** Fits a line by regressing the observed positions on their control values. */
    public static Fit fitPrismatic(List<Sample> samples) {
        return fit(JointSolver.fitPrismatic(measurements(samples)));
    }

    /**
     * Fits a plane, a circle within that plane, and a linear angle sweep. Probe densely enough that
     * successive distinct control values rotate by less than half a turn so phase can be unwrapped.
     */
    public static Fit fitRevolute(List<Sample> samples) {
        return fit(JointSolver.fitRevolute(measurements(samples)));
    }

    private static JointSolver.Chain geometry(Chain chain) {
        required(chain);
        return new JointSolver.Chain(chain.joints.stream().map(Chains::joint).toList(),
            vector(chain.tip), vector(chain.tipAxis));
    }

    private static JointSolver.Joint joint(Joint joint) {
        if (joint instanceof Revolute rotation) {
            return new JointSolver.Revolute(vector(rotation.pivot), vector(rotation.axis), rotation.limits);
        }
        return new JointSolver.Prismatic(vector(joint.axis()), joint.limits());
    }

    private static List<JointSolver.Sample> measurements(List<Sample> samples) {
        return required(samples).stream().map(sample ->
            new JointSolver.Sample(required(sample).control, vector(sample.position))).toList();
    }

    private static Fit fit(JointSolver.Fit result) {
        Joint joint = result.joint() instanceof JointSolver.Revolute rotation
            ? new Revolute(game(rotation.pivot()), game(rotation.axis()), null)
            : new Prismatic(game(result.joint().axis()), null);
        return new Fit(joint, result.perUnit(), result.zero(), game(result.reference()), result.residual());
    }

    private static Vec3 unit(Vec3 value) {
        return game(JointSolver.unit(vector(value)));
    }
}
