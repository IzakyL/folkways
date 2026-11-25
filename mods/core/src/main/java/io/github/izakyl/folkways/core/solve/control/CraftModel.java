package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Matrix3f;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Immutable geometry snapshot of a rigid craft driven by redstone-level actuators. Wrenches and angular velocity are
 * in body axes, position/velocity in world axes. The part records follow the source equations in
 * {@link CraftPhysics}; an adapter builds them from the blocks it identifies.
 */
public record CraftModel(double mass, Vec3 center, Matrix3d inertia, Vec3 size, Vec3 forward,
                         List<ControlPoint> points, List<Part> parts) {
    public CraftModel {
        inertia = new Matrix3d(inertia);
        points = List.copyOf(points);
        parts = List.copyOf(parts);
    }

    @Override
    public Matrix3d inertia() {
        return new Matrix3d(inertia);
    }

    public enum Channel {
        PROPELLERS, HOT_AIR, STEAM, STEER_LEFT, STEER_RIGHT, BRAKE;

        /** An Offroad wheel input: steering toward one side, or the brake. */
        public boolean wheel() {
            return this == STEER_LEFT || this == STEER_RIGHT || this == BRAKE;
        }

        /**
         * The input a wheel channel holds while the airborne controller flies: brakes applied, steering neutral.
         * Wheels exert nothing in free air; on a pad they hold the airframe with their strongest grip.
         */
        public int hold() {
            return this == BRAKE ? 15 : 0;
        }
    }

    public record ControlPoint(BlockPos terminal, BlockPos actuator, Channel channel, int delayTicks,
                               int initialInput) {
        public ControlPoint {
            if (delayTicks < 0 || initialInput < 0 || initialInput > 15) {
                throw new IllegalArgumentException("Invalid control-point state");
            }
        }

        public ControlPoint(BlockPos terminal, BlockPos actuator, Channel channel, int delayTicks) {
            this(terminal, actuator, channel, delayTicks, 0);
        }

        public ControlPoint delay(int ticks) {
            return new ControlPoint(terminal, actuator, channel, ticks, initialInput);
        }
    }

    public record Wrench(Vec3 force, Vec3 torque) {
        public static final Wrench ZERO = new Wrench(Vec3.ZERO, Vec3.ZERO);

        public Wrench add(Wrench other) {
            return new Wrench(force.add(other.force), torque.add(other.torque));
        }

        public double[] values() {
            return new double[] {force.x, force.y, force.z, torque.x, torque.y, torque.z};
        }
    }

    public record State(Vec3 position, Quaterniond orientation, Vec3 velocity, Vec3 angularVelocity) {
        public static State rest(Vec3 position) {
            return new State(position, new Quaterniond(), Vec3.ZERO, Vec3.ZERO);
        }

        public Vec3 world(Vec3 body) {
            return vector(orientation.transform(joml(body)));
        }

        public Vec3 local(Vec3 world) {
            return vector(orientation.transformInverse(joml(world)));
        }

        public Vec3 at(Vec3 arm) {
            return local(velocity).add(angularVelocity.cross(arm));
        }
    }

    /**
     * Terrain under the aircraft, as Offroad's wheel casts see it: the world height of the solid top face below a
     * column and its Sable block friction. Rigid block contact is not part of the actuator model: a resting
     * aircraft's blocks are carried by Sable's rigid contact, which the procedures handle separately.
     */
    public interface Ground {
        /** Free air: no wheel reaches anything. */
        Ground NONE = new Ground() {
            @Override
            public double height(double x, double z) {
                return Double.NaN;
            }

            @Override
            public double friction(double x, double z) {
                return 1;
            }
        };

        /** World height of the top face under the column, or NaN where nothing is in reach. */
        double height(double x, double z);

        /** Sable friction coefficient of that face (before Offroad's fudge). */
        double friction(double x, double z);

        static Ground flat(double height, double friction) {
            return new Ground() {
                @Override
                public double height(double x, double z) {
                    return height;
                }

                @Override
                public double friction(double x, double z) {
                    return friction;
                }
            };
        }
    }

    /** Surroundings: gravity, air pressure and, for wheels, the ground ({@link Ground#NONE} in free air). */
    public record Environment(Function<Vec3, Vec3> gravity, ToDoubleFunction<Vec3> pressure, int substeps,
                              double approximateDrag, Ground ground, boolean wheelSupport) {
        public Environment {
            if (substeps < 1 || substeps > 10 || approximateDrag < 0 || ground == null) {
                throw new IllegalArgumentException("Invalid simulation settings");
            }
        }

        public Environment(Function<Vec3, Vec3> gravity, ToDoubleFunction<Vec3> pressure, int substeps,
                           double approximateDrag, Ground ground) {
            this(gravity, pressure, substeps, approximateDrag, ground, true);
        }

        public Environment(Function<Vec3, Vec3> gravity, ToDoubleFunction<Vec3> pressure, int substeps,
                           double approximateDrag) {
            this(gravity, pressure, substeps, approximateDrag, Ground.NONE);
        }

        public Environment over(Ground value) {
            return new Environment(gravity, pressure, substeps, approximateDrag, value, wheelSupport);
        }

        /** Lift-off allocation keeps tire damping and grip, but asks actuators for the airborne wrench. */
        Environment withoutWheelSupport() {
            return new Environment(gravity, pressure, substeps, approximateDrag, ground, false);
        }
    }

    public interface Part {
        BlockPos pos();

        double[] initial();

        double[] targets(int[] input);

        double[] advance(double[] state, double[] target);

        default double[] advance(double[] state, double[] target, State body) {
            return advance(state, target);
        }

        default double[] steadyTargets(int[] input, State body) {
            return targets(input);
        }

        Wrench wrench(State body, double[] state, Environment environment, double dt);
    }

    public record Propeller(BlockPos pos, Vec3 arm, Vec3 direction, int point, double fullRpm, double fixedRpm,
                            double initialRotation, double sign, double response, double thrust,
                            double airflow) implements Part {
        @Override
        public double[] initial() {
            return new double[] {initialRotation};
        }

        @Override
        public double[] targets(int[] input) {
            return new double[] {CraftPhysics.angular(point < 0 ? fixedRpm
                : fullRpm * CraftPhysics.transmission(input[point]))};
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            return new double[] {CraftPhysics.chase(state[0], target[0], response)};
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            double pressure = env.pressure.applyAsDouble(body.position.add(body.world(arm)));
            Vec3 force = direction.scale(CraftPhysics.propeller(state[0], sign, thrust, airflow,
                body.at(arm).dot(direction), pressure));
            return at(arm, force);
        }
    }

    /** Native Sable momentum derivative: RPM approaches the drive by 1/32 per tick.
     * At constant wheel speed there is no drive torque, so a saturated wheel cannot provide sustained trim.
     */
    public record Flywheel(BlockPos pos, Vec3 momentumPerRpm, int point, double fullRpm, double fixedRpm,
                           double initialRpm) implements Part {
        @Override
        public double[] initial() {
            return new double[] {initialRpm, initialRpm};
        }

        @Override
        public double[] targets(int[] input) {
            double rpm = point < 0 ? fixedRpm : fullRpm * CraftPhysics.transmission(input[point]);
            return new double[] {rpm, rpm};
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            return new double[] {CraftPhysics.chase(state[0], target[0], 1 / 32.0), state[0]};
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            Vec3 momentum = momentumPerRpm.scale(state[0]);
            return new Wrench(Vec3.ZERO, momentumPerRpm.scale((state[0] - state[1]) / 0.05)
                .add(body.angularVelocity.cross(momentum)));
        }
    }

    public record SmartPropeller(Propeller propeller, boolean axisZ, boolean ceiling,
                                 double initialAngle) implements Part {
        @Override
        public BlockPos pos() {
            return propeller.pos();
        }

        private double angle(State body) {
            Quaterniond orientation = new Quaterniond(body.orientation());
            if (axisZ) {
                orientation.rotateY(Math.PI / 2);
            }
            var matrix = new Matrix3f().set(orientation);
            double degrees = -Math.toDegrees(Math.atan2(matrix.m01, matrix.m11));
            if (!axisZ) {
                degrees *= -1;
            }
            degrees = Math.clamp(degrees, -45, 45);
            return ceiling ? 180 - degrees : degrees;
        }

        @Override
        public double[] initial() {
            return new double[] {propeller.initialRotation(), initialAngle};
        }

        @Override
        public double[] targets(int[] input) {
            return new double[] {propeller.targets(input)[0], initialAngle};
        }

        @Override
        public double[] steadyTargets(int[] input, State body) {
            return new double[] {propeller.targets(input)[0], angle(body)};
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            return new double[] {CraftPhysics.chase(state[0], target[0], 0.15), target[1]};
        }

        @Override
        public double[] advance(double[] state, double[] target, State body) {
            return new double[] {CraftPhysics.chase(state[0], target[0], 0.15), angle(body)};
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            Vec3 arm = propeller.arm();
            // Aeronautics uses UP for airflow even when the actual thrust direction tilts.
            double pressure = env.pressure.applyAsDouble(body.position.add(body.world(arm)));
            double magnitude = CraftPhysics.propeller(state[0], propeller.sign(), propeller.thrust(),
                propeller.airflow(), body.at(arm).y, pressure);
            Vec3 hinge = axisZ ? new Vec3(-1, 0, 0) : new Vec3(0, 0, 1);
            Vec3 direction = vector(new Quaterniond().rotationAxis(-Math.toRadians(state[1]),
                hinge.x, hinge.y, hinge.z).transform(new Vector3d(0, 1, 0)));
            return at(arm, direction.scale(magnitude));
        }
    }

    /** Constant, isotropic floating-material drag, including Aeronautics' airtight wool hulls. */
    public record HullDrag(BlockPos pos, Vec3 arm, Matrix3d covariance, double scale, double friction,
                           boolean pressureScaled, boolean gravityScaled) implements Part {
        public HullDrag {
            covariance = new Matrix3d(covariance);
        }

        @Override
        public Matrix3d covariance() {
            return new Matrix3d(covariance);
        }

        @Override
        public double[] initial() {
            return new double[0];
        }

        @Override
        public double[] targets(int[] input) {
            return new double[0];
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            return state;
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            double coefficient = friction;
            if (pressureScaled) {
                coefficient *= env.pressure.applyAsDouble(body.position.add(body.world(arm)));
            }
            if (gravityScaled) {
                coefficient *= env.gravity.apply(body.position).length();
            }
            Vec3 force = body.at(arm).scale(-coefficient * scale);
            double trace = covariance.m00 + covariance.m11 + covariance.m22;
            Vec3 rotation = body.angularVelocity.scale(trace)
                .subtract(vector(covariance.transform(joml(body.angularVelocity)))).scale(-coefficient);
            return new Wrench(force, arm.cross(force).add(rotation));
        }
    }

    public record Sail(BlockPos pos, Vec3 arm, Vec3 normal, double parallel, double directionless,
                       double lift) implements Part {
        @Override
        public double[] initial() {
            return new double[0];
        }

        @Override
        public double[] targets(int[] input) {
            return new double[0];
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            return state.clone();
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            double pressure = env.pressure.applyAsDouble(body.position.add(body.world(arm)));
            return at(arm, CraftPhysics.sail(body.at(arm), normal, parallel, directionless, lift, pressure, dt));
        }
    }

    /**
     * One lifting gas in a balloon: {@code lift} is its lift per unit volume (times gravity), the rest its fill
     * dynamics and the control points that set its target volume. {@code source} is an opaque tag the adapter that
     * built the model uses to find the gas again (for example its mod's gas type); the model never reads it.
     */
    public record Gas(double initial, double lift, double filling, double emptying, double adjustment, double range,
                      double fixedTarget, int[] points, double[] volumes, Object source) {
        public Gas(double initial, double lift, double filling, double emptying, double adjustment, double range,
                   double fixedTarget, int[] points, double[] volumes) {
            this(initial, lift, filling, emptying, adjustment, range, fixedTarget, points, volumes, null);
        }

        double target(int[] input) {
            double total = fixedTarget;
            for (int i = 0; i < points.length; i++) {
                total += volumes[i] * input[points[i]] / 15.0;
            }
            return total;
        }
    }

    public record Balloon(BlockPos pos, Vec3 arm, Matrix3d covariance, double capacity, boolean leaking,
                          List<Gas> gases) implements Part {
        @Override
        public double[] initial() {
            return gases.stream().mapToDouble(Gas::initial).toArray();
        }

        @Override
        public double[] targets(int[] input) {
            double[] result = gases.stream().mapToDouble(gas -> leaking ? 0 : gas.target(input)).toArray();
            double total = 0;
            for (double value : result) {
                total += value;
            }
            double scale = total > capacity ? capacity / total : 1;
            for (int i = 0; i < result.length; i++) {
                result[i] *= scale;
            }
            return result;
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            double[] result = state.clone();
            for (int i = 0; i < result.length; i++) {
                Gas gas = gases.get(i);
                result[i] = CraftPhysics.gas(state[i], target[i], capacity, gas.filling, gas.emptying,
                    gas.adjustment, gas.range);
            }
            return result;
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            if (capacity <= 0) {
                return Wrench.ZERO;
            }
            Vec3 worldCenter = body.position.add(body.world(arm));
            double pressure = env.pressure.applyAsDouble(worldCenter);
            if (pressure < 1.0e-5) {
                return Wrench.ZERO;
            }
            double lift = 0;
            for (int i = 0; i < state.length; i++) {
                lift += state[i] * gases.get(i).lift;
            }
            Vec3 force = body.local(env.gravity.apply(worldCenter)).scale(-lift);
            Vec3 gradient = new Vec3(
                env.pressure.applyAsDouble(worldCenter.add(0.1, 0, 0)) - pressure,
                env.pressure.applyAsDouble(worldCenter.add(0, 0.1, 0)) - pressure,
                env.pressure.applyAsDouble(worldCenter.add(0, 0, 0.1)) - pressure).scale(10);
            Vec3 offset = arm.scale(pressure).add(vector(covariance.transform(joml(body.local(gradient))))
                .scale(1 / capacity));
            return new Wrench(force.scale(pressure), offset.cross(force));
        }
    }

    /**
     * Offroad wheel mount (Offroad 1.3.2 {@code WheelMountBlockEntity}). {@code arm} is the wheel center (the cell
     * beside the mount, where Offroad casts from and applies its force), {@code axis} the unsteered axle. State:
     * chased steering yaw and brake fraction. Offroad casts three rays along the body's down axis, at the wheel
     * center and one block ahead of and behind it along the rolling direction, and uses the shortest distance; it
     * applies a spring-damper along the terrain normal and viscous rolling/side friction in the body's horizontal
     * plane, every physics substep, with no Coulomb friction. {@code rpm} is the signed kinetic drive.
     */
    public record Wheel(BlockPos pos, Vec3 arm, Vec3 axis, int left, int right, int brake,
                        int fixedLeft, int fixedRight, int fixedBrake, double initialYaw,
                        double strength, double normalMass, double minimumFriction, double rpm,
                        double radius) implements Part {
        @Override
        public double[] initial() {
            return new double[] {initialYaw, fixedBrake / 15.0};
        }

        @Override
        public double[] targets(int[] input) {
            return new double[] {CraftPhysics.steering(left < 0 ? fixedLeft : input[left],
                right < 0 ? fixedRight : input[right]), (brake < 0 ? fixedBrake : input[brake]) / 15.0};
        }

        @Override
        public double[] advance(double[] state, double[] target) {
            return new double[] {CraftPhysics.chase(state[0], target[0], 0.4), target[1]};
        }

        /** Rolling direction in body axes at a steering yaw. */
        public Vec3 rolling(double yaw) {
            return vector(new Quaterniond().rotateY(yaw).transform(new Vector3d(axis.z, 0, axis.x)));
        }

        /** Axle in body axes at a steering yaw. */
        public Vec3 axle(double yaw) {
            return vector(new Quaterniond().rotateY(yaw).transform(joml(axis)));
        }

        /** Offroad's cast distance from the wheel center to the ground, or +infinity when nothing is hit. */
        public double cast(State body, double yaw, Ground ground) {
            Vec3 up = body.world(new Vec3(0, 1, 0));
            if (up.y < 0.5) {
                // Offroad ignores faces tilted more than 60 degrees from the body's up axis.
                return Double.POSITIVE_INFINITY;
            }
            Vec3 forward = rolling(yaw);
            double best = Double.POSITIVE_INFINITY;
            for (int ray = -1; ray <= 1; ray++) {
                Vec3 origin = body.position().add(body.world(arm.add(forward.scale(ray))));
                double height = ground.height(origin.x, origin.z);
                if (Double.isNaN(height)) {
                    continue;
                }
                double distance = (origin.y - height) / up.y;
                if (distance >= 0.05 && distance <= 5) {
                    best = Math.min(best, distance);
                }
            }
            return best;
        }

        @Override
        public Wrench wrench(State body, double[] state, Environment env, double dt) {
            double extension = cast(body, state[0], env.ground);
            if (!CraftPhysics.touching(extension, radius)) {
                return Wrench.ZERO;
            }
            Vec3 center = body.position().add(body.world(arm));
            double friction = Math.max(CraftPhysics.friction(env.ground.friction(center.x, center.z)),
                minimumFriction);
            return at(arm, CraftPhysics.wheel(body.at(arm), rolling(state[0]), axle(state[0]),
                body.local(new Vec3(0, 1, 0)), env.wheelSupport ? CraftPhysics.compression(extension, radius) : 0,
                strength, normalMass,
                friction, state[1], rpm));
        }
    }

    private void validate(int[] input) {
        if (input.length != points.size()) {
            throw new IllegalArgumentException("Expected one input per control point");
        }
        for (int value : input) {
            if (value < 0 || value > 15) {
                throw new IllegalArgumentException("Control inputs must be in 0..15");
            }
        }
    }

    public List<double[]> initial() {
        return parts.stream().map(Part::initial).toList();
    }

    public List<double[]> targets(int[] input) {
        validate(input);
        return parts.stream().map(part -> part.targets(input)).toList();
    }

    public List<double[]> targets(int[] input, State body) {
        validate(input);
        return parts.stream().map(part -> part.steadyTargets(input, body)).toList();
    }

    public Wrench wrench(State state, List<double[]> actuatorStates, Environment environment) {
        Wrench result = Wrench.ZERO;
        double dt = 0.05 / environment.substeps;
        for (int i = 0; i < parts.size(); i++) {
            result = result.add(parts.get(i).wrench(state, actuatorStates.get(i), environment, dt));
        }
        return result;
    }

    public record Simulation(State state, List<double[]> actuators, List<int[]> inputHistory) {
        public Simulation(State state, List<double[]> actuators) {
            this(state, actuators, List.of());
        }
    }

    /** Semi-implicit Euler with Rapier's reciprocal linear/angular damping; contact integration is approximate. */
    public Simulation tick(Simulation current, int[] input, Environment env) {
        return tick(current, input, env, null);
    }

    Simulation tick(Simulation current, int[] input, Environment env,
                    java.util.function.BiConsumer<State, State> trajectory) {
        validate(input);
        List<int[]> history = new ArrayList<>(current.inputHistory);
        history.add(input.clone());
        int[] delayed = new int[input.length];
        for (int p = 0; p < delayed.length; p++) {
            // Calibration counts the first following tick as one, not an extra idle tick.
            int index = history.size() - 1 - Math.max(0, points.get(p).delayTicks - 1);
            delayed[p] = index < 0 ? points.get(p).initialInput : history.get(index)[p];
        }
        int keep = points.stream().mapToInt(ControlPoint::delayTicks).max().orElse(0) + 1;
        if (history.size() > keep) {
            history = new ArrayList<>(history.subList(history.size() - keep, history.size()));
        }
        List<double[]> desired = targets(delayed);
        List<double[]> actuators = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            actuators.add(parts.get(i).advance(current.actuators.get(i), desired.get(i), current.state));
        }
        State body = integrate(current.state, actuators, env, Wrench.ZERO, trajectory);
        return new Simulation(body, List.copyOf(actuators), List.copyOf(history));
    }

    /**
     * Continuous fraction input at the delayed end of the command chain. Interpolation is in target state,
     * not in wrench: adjacent redstone levels have affine chase dynamics, including the full-input kink.
     */
    List<double[]> targetsContinuous(double[] fractions, State body) {
        if (fractions.length != points.size()) {
            throw new IllegalArgumentException("Expected one fraction per control point");
        }
        int[] lower = new int[fractions.length];
        double[] weights = new double[fractions.length];
        for (int point = 0; point < fractions.length; point++) {
            double level = fractions[point] * 15; // Sixteen redstone levels, including both endpoints.
            if (!Double.isFinite(level) || level < 0 || level > 15) {
                throw new IllegalArgumentException("Control fractions must be finite and in 0..1");
            }
            lower[point] = (int) Math.floor(level);
            weights[point] = level - lower[point];
        }
        List<double[]> result = new ArrayList<>();
        for (var part : parts) {
            if (part instanceof Balloon balloon) {
                boolean[] connected = new boolean[points.size()];
                for (var gas : balloon.gases()) {
                    for (int point : gas.points()) {
                        connected[point] = true;
                    }
                }
                result.add(interpolateTargets(part, lower, weights, connected, 0, body));
                continue;
            }
            double[] base = part.steadyTargets(lower, body);
            double[] target = base.clone();
            for (int point = 0; point < fractions.length; point++) {
                if (weights[point] == 0) {
                    continue;
                }
                lower[point]++;
                double[] upper = part.steadyTargets(lower, body);
                lower[point]--;
                for (int component = 0; component < target.length; component++) {
                    target[component] += weights[point] * (upper[component] - base[component]);
                }
            }
            result.add(target);
        }
        return List.copyOf(result);
    }

    /** Preserve shared gas capacity at every discrete corner, including its cross terms. */
    private static double[] interpolateTargets(Part part, int[] lower, double[] weights, boolean[] connected,
                                                int from, State body) {
        int point = from;
        while (point < connected.length && (!connected[point] || weights[point] == 0)) {
            point++;
        }
        if (point == connected.length) {
            return part.steadyTargets(lower, body);
        }
        double[] low = interpolateTargets(part, lower, weights, connected, point + 1, body);
        lower[point]++;
        double[] high = interpolateTargets(part, lower, weights, connected, point + 1, body);
        lower[point]--;
        for (int component = 0; component < low.length; component++) {
            low[component] += weights[point] * (high[component] - low[component]);
        }
        return low;
    }

    Simulation tickContinuous(State state, List<double[]> actuators, double[] delayedFractions, Environment env) {
        return tickContinuous(state, actuators, delayedFractions, env, Wrench.ZERO);
    }

    /** Disturbance force is world-frame; disturbance torque is body-frame. */
    Simulation tickContinuous(State state, List<double[]> actuators, double[] delayedFractions, Environment env,
                              Wrench disturbance) {
        var desired = targetsContinuous(delayedFractions, state);
        List<double[]> next = new ArrayList<>();
        for (int part = 0; part < parts.size(); part++) {
            next.add(parts.get(part).advance(actuators.get(part), desired.get(part), state));
        }
        return new Simulation(integrate(state, next, env, disturbance, null), List.copyOf(next));
    }

    private State integrate(State initial, List<double[]> actuators, Environment env, Wrench disturbance,
                            java.util.function.BiConsumer<State, State> trajectory) {
        State body = initial;
        double dt = 0.05 / env.substeps; // One Minecraft tick, divided into the configured physics substeps.
        Matrix3d inverse = new Matrix3d(inertia).invert();
        for (int step = 0; step < env.substeps; step++) {
            Wrench w = wrench(body, actuators, env);
            Vec3 velocity = body.velocity.add(body.world(w.force).add(disturbance.force).scale(dt / mass))
                .add(env.gravity.apply(body.position).scale(dt)).scale(1 / (1 + env.approximateDrag * dt));
            Vec3 angularMomentum = vector(inertia.transform(joml(body.angularVelocity)));
            Vec3 angular = body.angularVelocity.add(vector(inverse.transform(joml(w.torque.add(disturbance.torque)
                .subtract(body.angularVelocity.cross(angularMomentum))))).scale(dt))
                .scale(1 / (1 + env.approximateDrag * dt));
            Quaterniond orientation = new Quaterniond(body.orientation);
            double speed = angular.length();
            if (speed > 1.0e-10) { // Numerical axis-angle normalization tolerance, in radians/second.
                orientation.mul(new Quaterniond().rotationAxis(speed * dt, angular.x / speed,
                    angular.y / speed, angular.z / speed)).normalize();
            }
            var next = new State(body.position.add(velocity.scale(dt)), orientation, velocity, angular);
            if (trajectory != null) {
                trajectory.accept(body, next);
            }
            body = next;
        }
        return body;
    }

    private static Wrench at(Vec3 arm, Vec3 force) {
        return new Wrench(force, arm.cross(force));
    }

    public static Vec3 vector(Vector3dc vector) {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }

    public static Vector3d joml(Vec3 vector) {
        return new Vector3d(vector.x, vector.y, vector.z);
    }
}
