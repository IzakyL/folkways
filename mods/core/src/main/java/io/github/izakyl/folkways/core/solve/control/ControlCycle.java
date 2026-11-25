package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** A deterministic part/work quota shared by live control and mission certification. */
final class ControlCycle {
    static final int WORK_PER_TICK = 8192;
    private final CraftModel model;
    private final CraftModel.State state;
    private CraftModel.Environment environment;
    private final Tracking.Request request;
    private final Allocation allocation;
    private final int[] source;
    private final int[] constraints;
    private final List<double[]> response;
    private final double reserve;
    private final Vec3 attitudeFrequencies;
    private final boolean carried;
    private CraftModel.Wrench required;
    private CraftModel.Wrench achieved = CraftModel.Wrench.ZERO;
    private int check;
    private GroundMode groundMode = GroundMode.AIR;
    private boolean runway;
    private boolean allocated;
    private boolean started;
    private boolean done;

    ControlCycle(CraftModel model, CraftModel.State state, CraftModel.Environment environment,
                         Tracking.Request request, Allocation allocation, int[] source,
                         List<double[]> response, IntUnaryOperator constraint, double reserve,
                         Vec3 attitudeFrequencies) {
        this(model, state, environment, request, allocation, source, response, constraint, reserve,
            attitudeFrequencies, false);
    }

    /**
     * Allocates one {@link Tracking.Request} (world force, body torque, feed-forward fractions and spool
     * lead) at the forecast state. A {@code carried} cycle runs while pad contact holds the airframe level: it
     * requests exactly the force with zero moment about the mass center, which keeps the center of pressure
     * above the mass center (the adapter's pad contact model).
     */
    ControlCycle(CraftModel model, CraftModel.State state, CraftModel.Environment environment,
                         Tracking.Request request, Allocation allocation, int[] source,
                         List<double[]> response, IntUnaryOperator constraint, double reserve,
                         Vec3 attitudeFrequencies, boolean carried) {
        this.attitudeFrequencies = attitudeFrequencies;
        this.carried = carried;
        this.model = model;
        this.state = state;
        this.environment = environment;
        this.request = request;
        this.allocation = allocation;
        this.source = source.clone();
        this.response = response.stream().map(double[]::clone).toList();
        this.reserve = reserve;
        constraints = new int[source.length];
        for (int point = 0; point < source.length; point++) {
            var channel = model.points().get(point).channel();
            // Wheels exert nothing in free air; the controller holds their brakes on and steering neutral.
            constraints[point] = channel.wheel() ? channel.hold() : constraint.applyAsInt(point);
        }
        required = new CraftModel.Wrench(state.local(request.force()), carried ? Vec3.ZERO : request.torque());
    }

    ControlCycle contact(GroundMode mode, int steering) {
        groundMode = mode;
        runway = true;
        if (mode == GroundMode.LIFTOFF) {
            environment = environment.withoutWheelSupport();
        }
        for (int point = 0; point < constraints.length; point++) {
            constraints[point] = mode.constraint(model.points().get(point).channel(), steering);
        }
        return this;
    }

    boolean advance(int budget) {
        for (int item = 0; item < budget && !done; item++) {
            if (!started) {
                double weight = model.mass() * environment.gravity().apply(state.position()).length();
                double length = Math.max(1, model.size().length() / 2);
                // A feasible steady wrench can require several rotors to spool together. Refining
                // one discrete rotor at a time can erase the coupled command to gain zero moment
                // at zero lift. Retain the global command through this actuator transient.
                boolean rolling = groundMode == GroundMode.GROUND
                    || groundMode == GroundMode.BRAKE;
                boolean prepare = groundMode == GroundMode.PREPARE;
                allocation.contactSupported(rolling ? Allocation.gearAxes() : 0,
                    groundMode == GroundMode.AIR ? 0
                        : rolling ? Allocation.tireAxes(model) | 1 << 1
                            : (Allocation.tireAxes(model) & ~(1 << 4)) | (prepare ? 1 << 1 : 0));
                allocation.preserveCoupledSeed(true);
                allocation.feedForward(request.preferred(), request.rates(), request.leadTimes(),
                    request.wrenchRate());
                allocation.equalize(request.equalization(), response, request.next(), request.driftLead());
                allocation.response(settledThrust());
                allocation.cacheResponses(true);
                Vec3 up = state.local(Envelope.up(environment, state.position()));
                Vec3 forward = state.local(request.forward());
                // A fixed wing loses its support with airspeed: after moments, preserve thrust before the
                // remaining forces. Hover aircraft keep their existing support-first allocation.
                allocation.flightPriority(groundMode == GroundMode.AIR
                    ? runway ? forward : up : null, runway ? up : forward, weight * Trim.ACCURACY);
                allocation.momentTolerance(Double.NaN);
                allocation.begin(state, environment, required.values(), length, source, point -> constraints[point]);
                started = true;
            } else if (!allocated) {
                if (!allocation.done()) {
                    allocation.step();
                } else {
                    allocated = true;
                }
            } else if (check < model.parts().size()) {
                int[] input = inputs();
                var part = model.parts().get(check);
                var actual = part.advance(response.get(check), part.steadyTargets(input, state), state);
                achieved = achieved.add(part.wrench(state, actual, environment, 0.05 / environment.substeps()));
                check++;
            } else {
                done = true;
            }
        }
        return done;
    }

    /**
     * A propeller's thrust follows its speed, which lags the command. Allocated over one tick from the forecast
     * speed, a lag of response r needs 1/r times the steady change: slow rotors saturate and alternate between
     * bounds, and the next forecast (which assumed the previous command) sees the opposite error. So airborne a
     * propeller is allocated by the thrust it settles at, and the spool lead of the required wrench's rate
     * (reference and feedback) is added to the command ({@link Allocation#feedForward}). A flywheel's moment exists only while its speed changes and is
     * still allocated over the next tick.
     */
    private List<double[]> settledThrust() {
        var result = new ArrayList<double[]>(response.size());
        for (int index = 0; index < response.size(); index++) {
            var part = model.parts().get(index);
            result.add(part instanceof CraftModel.Propeller || part instanceof CraftModel.SmartPropeller
                ? null : response.get(index));
        }
        return result;
    }

    int[] inputs() {
        int[] result = new int[source.length];
        for (int point = 0; point < result.length; point++) {
            result[point] = allocation.input(point);
        }
        return result;
    }

    /**
     * Whether the actuator range cut this cycle's allocation ({@link Allocation#limited}): the condition
     * under which the tracker's integrators must hold. Valid once done.
     */
    boolean bounded() {
        return done && allocation.limited();
    }

    /**
     * Diagnostic: the delivered wrench is off the required one by more than the reserve. Force is compared with
     * {@code reserve * W}. A moment error is judged by what it does to the attitude: {@code tracking} carries the
     * attitude loop's response to the moment errors delivered so far, per body axis
     * {@code e'' = -(w^2 e + 2 w e') - (I^-1 dM)_axis} with the loop's own frequencies, and a tilt of that angle
     * turns {@code W sin e} of thrust sideways, which is compared with the same reserve. (Per tick and per
     * {@code W L}, a moment error of the reserve would hold tens of degrees on these loops; a high-frequency one
     * is filtered by the inertia instead.) Advances {@code tracking}'s response by one cycle; call once per
     * finished cycle.
     */
    boolean saturated(Tracking.State tracking) {
        if (!done) {
            return false;
        }
        double weight = model.mass() * environment.gravity().apply(state.position()).length();
        Vec3 force = state.world(achieved.force().subtract(required.force()));
        var error = CraftModel.joml(achieved.torque().subtract(required.torque()));
        new org.joml.Matrix3d(model.inertia()).invert().transform(error);
        double[] acceleration = {error.x, error.y, error.z};
        double[] frequency = {attitudeFrequencies.x, attitudeFrequencies.y, attitudeFrequencies.z};
        double[] angle = {tracking.disturbance.x, tracking.disturbance.y, tracking.disturbance.z};
        double[] rate = {tracking.disturbanceRate.x, tracking.disturbanceRate.y, tracking.disturbanceRate.z};
        double seconds = 0.05;
        for (int axis = 0; axis < 3; axis++) {
            double w = frequency[axis];
            rate[axis] += (-(w * w * angle[axis] + 2 * w * rate[axis]) - acceleration[axis]) * seconds;
            angle[axis] += rate[axis] * seconds;
        }
        tracking.disturbance = new Vec3(angle[0], angle[1], angle[2]);
        tracking.disturbanceRate = new Vec3(rate[0], rate[1], rate[2]);
        double tilt = Math.min(Math.PI / 2, Math.sqrt(angle[0] * angle[0] + angle[1] * angle[1]
            + angle[2] * angle[2]));
        return Math.max(force.length() / weight, Math.sin(tilt)) > reserve;
    }

    /**
     * Kinematic delay compensation, identical for every airframe: the body coasts at its measured velocities and
     * each actuator follows its own response model over the command delay, driven by the inputs already in flight
     * for its control point ({@code actual.inputHistory()}, oldest first, ending with the last command sent) and
     * by {@code input} beyond them. No dynamics forecast is run.
     */
    static CraftModel.Simulation predict(CraftModel model, CraftModel.Simulation actual, int[] input,
                                             CraftModel.Environment environment) {
        int delay = model.points().stream().mapToInt(CraftModel.ControlPoint::delayTicks).max().orElse(0);
        int ahead = Math.max(0, delay - 1);
        double seconds = ahead * 0.05;
        var body = actual.state();
        Quaterniond orientation = new Quaterniond(body.orientation());
        double speed = body.angularVelocity().length();
        if (speed > 1.0e-5) {
            Vec3 axis = body.angularVelocity().scale(1 / speed);
            orientation.rotateAxis(speed * seconds, axis.x, axis.y, axis.z);
        }
        List<int[]> history = new ArrayList<>(actual.inputHistory());
        List<double[]> response = new ArrayList<>();
        for (int index = 0; index < model.parts().size(); index++) {
            response.add(actual.actuators().get(index).clone());
        }
        for (int tick = 0; tick < ahead; tick++) {
            // The command of each future tick is not known yet: the latest one stands in for it.
            history.add(input);
            int[] delayed = new int[input.length];
            for (int point = 0; point < delayed.length; point++) {
                int index = history.size() - 1 - Math.max(0, model.points().get(point).delayTicks() - 1);
                delayed[point] = index < 0 ? input[point] : history.get(index)[point];
            }
            for (int index = 0; index < model.parts().size(); index++) {
                var part = model.parts().get(index);
                response.set(index, part.advance(response.get(index), part.steadyTargets(delayed, body), body));
            }
        }
        return new CraftModel.Simulation(new CraftModel.State(body.position().add(body.velocity().scale(seconds)),
            orientation, body.velocity(), body.angularVelocity()), response, actual.inputHistory());
    }
}
