package io.github.izakyl.folkways.core.solve.control;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;

/**
 * Airborne reference tracking: feed-forward from the reference at the mission clock, feedback on the small
 * remaining error. Used by live flight.
 *
 * <p><b>Feed-forward.</b> The reference supplies the acceleration, attitude, body rates and angular acceleration,
 * the feed-forward actuator fractions and their rates. Nothing is solved for the measured state: the required
 * force is {@code m (a_ref + da - g + drag v)} (drag at the measured velocity, which the model knows exactly) and
 * the required torque {@code I (alpha_ref + dalpha + drag w) + w x I w}.
 *
 * <p><b>Translational feedback.</b> Position and velocity errors give an acceleration correction per world axis
 * {@code da = w^2 e_p + 2 w e_v + w_i}, with {@code dw_i/dt = (4/27) w^3 e_p}: poles at {@code -w/3} (double) and
 * {@code -4w/3} on a double integrator. {@code w} is the plan's horizontal frequency on the horizontal axes (a
 * loop closed around the attitude loop) and its vertical frequency on the vertical axis (closed around the
 * actuator response only), each the largest that keeps 45 degrees of phase margin over the cascade below it
 * (measured by {@link FlightPlan}). The
 * correction is bounded by the plan's acceleration authority; the integral is frozen while that bound or the
 * allocation saturates.
 *
 * <p><b>Correction attitude.</b> A horizontal correction that the actuators cannot push at the current attitude
 * needs a tilt. The trim grid's exact gradient {@code d(pitch, roll, fractions)/d(lateral, longitudinal)} at the
 * reference demand maps the heading-frame components of {@code da} linearly into a pitch/roll and fraction change
 * of the trim: no attitude search runs per tick. The vertical correction needs no tilt (the allocation carries
 * it) and is not a grid axis.
 *
 * <p><b>Rotational feedback.</b> Per body axis, on the attitude error to the corrected trim attitude and the rate
 * error to the reference body rate plus the correction tilt's own rate (a backward difference of the commanded
 * correction), {@code dalpha = w_a^2 theta + 2 w_a (w_ref - w) + w_ai} with the same pole
 * placement as the translational loop ({@code dw_ai/dt = (4/27) w_a^3 theta}). {@code w_a} are the plan's attitude
 * frequencies ({@link FlightLimits#of}: inertia over measured moment authority, and 45 degrees of phase
 * margin with the actuator delay, slowest spool and cycle time treated as dead time). The feedback torque is
 * bounded by the measured moment authority.
 *
 * <p><b>Allocation and actuators.</b> The allocation fits the required wrench at the forecast state but stays
 * closest to the reference fractions plus the grid's fraction change, so it allocates only the correction
 * ({@link Allocation#feedForward}). The fitted fractions are then led along the reference so that spooling
 * actuators deliver them on time, and every propeller control is equalized to the slowest spool
 * ({@link Allocation#equalize}), so that neither a reference change nor a feedback change is delivered by
 * the fast rotors first. The feedback is led the same way, by its own backward-difference rate in the required
 * wrench rate, so the loops see only the forecast and cycle dead time ({@link FlightLimits#feedbackSeconds}).
 */
final class Tracking {
    private Tracking() {
    }

    /** A time-parameterised reference. */
    interface Source {
        Reference.Point sample(double time);

        /** Reference end; infinite for steady procedures. */
        double duration();

        default GroundMode contact(double time) {
            return GroundMode.AIR;
        }

        /** Largest upward world force the tracker may request at {@code time}. */
        default double supportCap(double time) {
            return Double.POSITIVE_INFINITY;
        }
    }

    /**
     * One control request. {@code force} is world, {@code torque} body. Feed-forward ({@code null} entries disable
     * it): {@code preferred} fractions to stay near, the reference fraction {@code rates}, each control's
     * {@code leadTimes} and the required body {@code wrenchRate} (force then torque, per second) along the
     * reference. Equalization: {@code equalization} gains, the forecast state one tick on ({@code next}) and the
     * per-control {@code driftLead} for the state drift of delivered thrust.
     */
    record Request(Vec3 force, Vec3 torque, double[] preferred, double[] rates, double[] leadTimes,
                   double[] wrenchRate, double[] equalization, CraftModel.State next, double[] driftLead,
                   Quaterniond attitude, Vec3 forward) {
    }

    /** Controller memory and tracking statistics. */
    static final class State {
        Vec3 integral = Vec3.ZERO;
        /** Last horizontal correction (lateral, longitudinal heading-frame acceleration), for its rate; null at first. */
        double[] tilt;
        /** Last feedback wrench (body force, body torque), for its rate; null at first. */
        double[] feedback;
        /** Body-axis angular acceleration integral of the attitude loop. */
        Vec3 attitudeIntegral = Vec3.ZERO;
        boolean saturated;
        /** Attitude loop's response to the delivered moment errors (diagnostic, {@link ControlCycle}). */
        Vec3 disturbance = Vec3.ZERO;
        Vec3 disturbanceRate = Vec3.ZERO;
        /** Time spent carried by the pad in the current takeoff. */
        double carriedSeconds;
        long samples;
        double positionSquares;
        double maximumPosition;
        double maximumVelocity;
        double maximumAttitude;
        long saturatedTicks;
        /** Saturated ticks with an attitude error beyond the reserve angle, {@code asin(reserve)}. */
        long tiltedTicks;
        long ticks;

        /** Records the tracking error of the actual (not forecast) state against the reference at its time. */
        void record(Reference.Point reference, CraftModel.State actual, boolean saturatedNow,
                    double reserve) {
            double position = reference.position().distanceTo(actual.position());
            double attitude = angle(actual.orientation(), reference.attitude());
            samples++;
            positionSquares += position * position;
            maximumPosition = Math.max(maximumPosition, position);
            maximumVelocity = Math.max(maximumVelocity, reference.velocity().distanceTo(actual.velocity()));
            maximumAttitude = Math.max(maximumAttitude, attitude);
            ticks++;
            saturatedTicks += saturatedNow ? 1 : 0;
            tiltedTicks += saturatedNow && Math.sin(attitude) > reserve ? 1 : 0;
        }

        double rmsPosition() {
            return samples == 0 ? 0 : Math.sqrt(positionSquares / samples);
        }

        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT,
                "tracking[rmsPosition=%.4f,maxPosition=%.4f,maxVelocity=%.4f,maxAttitudeDeg=%.3f,saturated=%d/%d,"
                    + "tilted=%d]", rmsPosition(), maximumPosition, maximumVelocity, Math.toDegrees(maximumAttitude),
                saturatedTicks, ticks, tiltedTicks);
        }
    }

    private static Quaterniond rotate(Quaterniond orientation, Vec3 omega, double seconds) {
        var result = new Quaterniond(orientation);
        double speed = omega.length();
        if (speed > 1.0e-10) {
            result.mul(new Quaterniond().rotationAxis(speed * seconds, omega.x / speed, omega.y / speed,
                omega.z / speed)).normalize();
        }
        return result;
    }

    static double angle(Quaterniond from, Quaterniond to) {
        var relative = new Quaterniond(from).conjugate().mul(to).normalize();
        return 2 * Math.acos(Math.min(1, Math.abs(relative.w)));
    }

    /** Translational loop frequencies per world axis: horizontal on x and z, vertical on y. */
    static Vec3 frequency(FlightPlan plan) {
        double horizontal = plan.lateralFrequency();
        return new Vec3(horizontal, plan.verticalFrequency(), horizontal);
    }

    /**
     * Command time ahead of the measured state: the control-point dead time that {@link ControlCycle#predict}
     * forecasts across. The reference is sampled there, so feed-forward and forecast refer to the same instant.
     */
    static double forecastSeconds(CraftModel model) {
        int delay = model.points().stream().mapToInt(CraftModel.ControlPoint::delayTicks).max().orElse(0);
        return Math.max(0, delay - 1) * 0.05;
    }

    /**
     * Per-tick first-order response of each control: the slowest part it drives (a propeller's spool, a smart
     * propeller's 0.15, a flywheel's 1/32, a gas's fill or empty rate), 1 for a control that drives nothing slower.
     */
    static double[] responses(CraftModel model) {
        double[] result = new double[model.points().size()];
        java.util.Arrays.fill(result, 1);
        for (var part : model.parts()) {
            if (part instanceof CraftModel.Propeller propeller && propeller.point() >= 0) {
                result[propeller.point()] = Math.min(result[propeller.point()], propeller.response());
            } else if (part instanceof CraftModel.SmartPropeller smart && smart.propeller().point() >= 0) {
                result[smart.propeller().point()] = Math.min(result[smart.propeller().point()], 0.15);
            } else if (part instanceof CraftModel.Flywheel wheel && wheel.point() >= 0) {
                result[wheel.point()] = Math.min(result[wheel.point()], 1 / 32.0);
            } else if (part instanceof CraftModel.Balloon balloon) {
                for (var gas : balloon.gases()) {
                    for (int control : gas.points()) {
                        result[control] = Math.min(result[control], 1 / Math.max(1, Math.max(gas.filling(),
                            gas.emptying())));
                    }
                }
            }
        }
        for (int control = 0; control < result.length; control++) {
            result[control] = Math.max(result[control], 1.0e-6);
        }
        return result;
    }

    /** Half-width of the central difference of the reference's body wrench. */
    private static final double WRENCH_STEP = 0.025;

    /**
     * The tracking request for the forecast state {@code body}, with the reference sampled at {@code time} (the
     * mission clock plus {@link #forecastSeconds}).
     */
    static Request track(CraftModel model, CraftModel.Environment environment, FlightPlan plan,
                         double bankLimit, Source source, double time, CraftModel.State body, State state,
                         double seconds) {
        var reference = source.sample(time);
        Vec3 forward = Trajectory.forward(reference.heading());
        Vec3 gravity = environment.gravity().apply(body.position());
        double drag = environment.approximateDrag();
        double mass = model.mass();
        var limits = plan.limits();
        // Translation.
        Vec3 w = frequency(plan);
        Vec3 positionError = reference.position().subtract(body.position());
        Vec3 velocityError = reference.velocity().subtract(body.velocity());
        Vec3 raw = positionError.multiply(w).multiply(w).add(velocityError.multiply(w).scale(2)).add(state.integral);
        // The correction saturates at the measured authority of its own axis. The vertical axis used to share the
        // weakest horizontal limit, so an arrest could not command the vertical authority the envelope's safe
        // descent rate is derived from and ran past its height budget.
        double maximum = Math.min(Math.min(limits.forwardAcceleration(), limits.deceleration()),
            limits.lateralAcceleration());
        double vertical = limits.verticalAcceleration();
        Vec3 horizontal = new Vec3(raw.x, 0, raw.z);
        if (horizontal.lengthSqr() > maximum * maximum) {
            horizontal = horizontal.normalize().scale(maximum);
        }
        Vec3 correction = horizontal.add(0, Math.clamp(raw.y, -vertical, vertical), 0);
        if (plan.runwayOnly()) {
            // Keep feedback inside the witnessed speed corridor; half its upper margin covers actuator lag.
            double speed = body.velocity().dot(forward);
            double minimum = Math.min(plan.corridor().minimum(), Math.max(0, reference.velocity().dot(forward)));
            double maximumSpeed = plan.corridor().maximum();
            double along = reference.acceleration().dot(forward) + correction.dot(forward);
            double safe = Math.clamp(along, 2 * w.x * (minimum - speed), 2 * w.x * (maximumSpeed - speed));
            correction = correction.add(forward.scale(safe - along));
        }
        boolean bounded = correction.distanceToSqr(raw) > 1.0e-18;
        double[] integral = {state.integral.x, state.integral.y, state.integral.z};
        double[] errors = {positionError.x, positionError.y, positionError.z};
        double[] gains = {w.x, w.y, w.z};
        for (int axis = 0; axis < 3; axis++) {
            if (!state.saturated && !bounded || errors[axis] * integral[axis] < 0) {
                double f = gains[axis];
                double bound = axis == 1 ? vertical : maximum;
                integral[axis] = Math.clamp(integral[axis] + errors[axis] * FlightPlan.INTEGRAL * f * f * f
                    * seconds, -bound, bound);
            }
        }
        state.integral = new Vec3(integral[0], integral[1], integral[2]);
        // Correction attitude from the trim sensitivities at the reference demand.
        Vec3 right = Trajectory.right(reference.heading());
        double lateral = correction.dot(right);
        double longitudinal = correction.dot(forward);
        double[][] sensitivity = sensitivity(model, plan.trimMap(), reference);
        int controls = reference.fractions().length;
        double[] preferred = reference.fractions().clone();
        double pitch = reference.pitch();
        double roll = reference.roll();
        if (sensitivity != null) {
            pitch += sensitivity[0][0] * lateral + sensitivity[0][1] * longitudinal;
            roll += sensitivity[1][0] * lateral + sensitivity[1][1] * longitudinal;
            for (int control = 0; control < controls; control++) {
                preferred[control] = Math.clamp(preferred[control] + sensitivity[2 + control][0] * lateral
                    + sensitivity[2 + control][1] * longitudinal, 0, 1);
            }
        }
        pitch = Math.clamp(pitch, -bankLimit, bankLimit);
        roll = Math.clamp(roll, -bankLimit, bankLimit);
        // The correction tilt's own rate: the trim gradient times a backward difference of the commanded
        // correction (no measured signal is differentiated, and the gradient's own change along the reference is
        // the reference's business). The attitude loop then damps the error to the moving correction instead of the
        // measured rate, which is what lets the horizontal loop close near half the attitude frequency.
        double pitchRate = 0;
        double rollRate = 0;
        if (state.tilt != null && seconds > 0 && sensitivity != null && pitch > -bankLimit && pitch < bankLimit
                && roll > -bankLimit && roll < bankLimit) {
            double lateralRate = (lateral - state.tilt[0]) / seconds;
            double longitudinalRate = (longitudinal - state.tilt[1]) / seconds;
            pitchRate = sensitivity[0][0] * lateralRate + sensitivity[0][1] * longitudinalRate;
            rollRate = sensitivity[1][0] * lateralRate + sensitivity[1][1] * longitudinalRate;
        }
        state.tilt = new double[] {lateral, longitudinal};
        Vec3 correctionRate = TrimGrid.bodyRates(model.forward(), roll, pitchRate, rollRate, 0, 0)[0];
        double yaw = reference.heading() - Trajectory.heading(model.forward());
        Quaterniond desired = new Quaterniond().rotationY(yaw).mul(Trim.orientation(model, pitch, roll));
        var rotation = rotation(model, body, reference, desired, correctionRate, state, limits, drag, seconds);
        Vec3 torque = rotation.torque();
        Vec3 corrective = rotation.corrective();
        Vec3 omega = body.angularVelocity();
        Vec3 desiredAcceleration = rotation.acceleration();
        Vec3 force = reference.acceleration().add(correction).subtract(gravity).add(body.velocity().scale(drag))
            .scale(mass);
        force = new Vec3(force.x, Math.min(force.y, source.supportCap(time)), force.z);
        // Feed-forward rates along the reference, and the state one tick on for the drift of delivered thrust.
        double[] after = wrench(source.sample(time + WRENCH_STEP));
        double[] before = wrench(source.sample(time - WRENCH_STEP));
        double[] wrenchRate = new double[6];
        for (int axis = 0; axis < 6; axis++) {
            wrenchRate[axis] = (after[axis] - before[axis]) / (2 * WRENCH_STEP);
        }
        // The feedback's own rate (a backward difference of what this loop commanded, body axes), so the
        // allocation leads its change through the spool like the reference's (FlightLimits#feedbackSeconds).
        Vec3 feedbackForce = body.local(correction.scale(mass));
        double[] commanded = {feedbackForce.x, feedbackForce.y, feedbackForce.z, corrective.x, corrective.y,
            corrective.z};
        feedbackRate(state, commanded, seconds, wrenchRate);
        var next = new CraftModel.State(body.position().add(body.velocity().scale(0.05)),
            rotate(body.orientation(), omega, 0.05), body.velocity().add(reference.acceleration().scale(0.05)),
            omega.add(desiredAcceleration.scale(0.05)));
        return new Request(force, torque, preferred, rates(model, reference), leadTimes(model), wrenchRate,
            equalization(model), next, driftLead(model), desired, forward);
    }

    record Rotation(Vec3 torque, Vec3 corrective, Vec3 acceleration) {
    }

    /** The common attitude PID, including spool bias rejection, used in air and while wheels unload. */
    static Rotation rotation(CraftModel model, CraftModel.State body, Reference.Point reference,
                             Quaterniond desired, Vec3 correctionRate, State state, FlightLimits limits,
                             double drag, double seconds) {
        return rotation(model, body, reference, desired, correctionRate, state, limits, drag, seconds, false);
    }

    static Rotation rotation(CraftModel model, CraftModel.State body, Reference.Point reference,
                             Quaterniond desired, Vec3 correctionRate, State state, FlightLimits limits,
                             double drag, double seconds, boolean supported) {
        // Rotation: reference rates, carried into the current body axes, plus PID on the attitude error.
        Quaterniond relative = new Quaterniond(body.orientation()).conjugate().mul(desired).normalize();
        if (relative.w < 0) {
            relative.mul(-1);
        }
        Vec3 omega = body.angularVelocity();
        Vec3 desiredRate = CraftModel.vector(relative.transform(CraftModel.joml(
            reference.angularVelocity().add(correctionRate))));
        Vec3 desiredAcceleration = CraftModel.vector(relative.transform(
            CraftModel.joml(reference.angularAcceleration())));
        Vec3 frequency = limits.frequencies();
        Vec3 rate = desiredRate.subtract(omega);
        double[] angle = {2 * relative.x, 2 * relative.y, 2 * relative.z};
        double[] rateErrors = {rate.x, rate.y, rate.z};
        double[] frequencies = {frequency.x, frequency.y, frequency.z};
        double[] memory = {state.attitudeIntegral.x, state.attitudeIntegral.y, state.attitudeIntegral.z};
        double[] feedback = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            double f = frequencies[axis];
            feedback[axis] = f * f * angle[axis] + 2 * f * rateErrors[axis] + memory[axis];
        }
        Matrix3d inertia = model.inertia();
        Vec3 unbounded = CraftModel.vector(inertia.transform(new org.joml.Vector3d(feedback[0], feedback[1],
            feedback[2])));
        Vec3 moments = limits.moments();
        // While supported, the springs' large transient moments belong in the joint allocation too. The
        // airborne reserve moment is not a bound on cancelling a gear reaction; the actuator box is the bound.
        Vec3 corrective = supported ? unbounded : new Vec3(Math.clamp(unbounded.x, -moments.x, moments.x),
            Math.clamp(unbounded.y, -moments.y, moments.y), Math.clamp(unbounded.z, -moments.z, moments.z));
        boolean limited = corrective.distanceToSqr(unbounded) > 1.0e-18;
        for (int axis = 0; axis < 3; axis++) {
            // An integral rejects a steady moment bias (spool, delay and quantization mismatch between
            // actuators) that a PD would leave as an attitude offset of bias / (I w^2).
            if (!state.saturated && !limited || angle[axis] * memory[axis] < 0) {
                double f = frequencies[axis];
                memory[axis] += angle[axis] * FlightPlan.INTEGRAL * f * f * f * seconds;
            }
        }
        state.attitudeIntegral = new Vec3(memory[0], memory[1], memory[2]);
        Vec3 momentum = CraftModel.vector(inertia.transform(CraftModel.joml(omega)));
        Vec3 torque = CraftModel.vector(inertia.transform(CraftModel.joml(desiredAcceleration
            .add(omega.scale(drag))))).add(omega.cross(momentum)).add(corrective);
        return new Rotation(torque, corrective, desiredAcceleration);
    }

    static void feedbackRate(State state, double[] commanded, double seconds, double[] wrenchRate) {
        if (state.feedback != null && seconds > 0) {
            for (int axis = 0; axis < 6; axis++) {
                wrenchRate[axis] += (commanded[axis] - state.feedback[axis]) / seconds;
            }
        }
        state.feedback = commanded;
    }

    /** Required body wrench of a reference point: world force in its own body axes, then its body torque. */
    private static double[] wrench(Reference.Point point) {
        Vec3 force = CraftModel.vector(new Quaterniond(point.attitude()).transformInverse(
            CraftModel.joml(point.force())));
        Vec3 torque = point.torque();
        return new double[] {force.x, force.y, force.z, torque.x, torque.y, torque.z};
    }

    /** Reference fraction rates: its commands lead its fractions by each control's spool, {@code 0.05 / r}. */
    static double[] rates(CraftModel model, Reference.Point reference) {
        double[] responses = Tracking.responses(model);
        double[] result = new double[responses.length];
        for (int control = 0; control < result.length; control++) {
            result[control] = (reference.commands()[control] - reference.fractions()[control]) * responses[control]
                / 0.05;
        }
        return result;
    }

    /**
     * Feed-forward lead time of each control. An equalized control responds like the slowest propeller
     * {@code r_s}: a first-order chase by {@code r} per tick follows a fraction trajectory exactly when commanded
     * {@code 0.05 / r} seconds of its rate ahead (after equalization this is exactly the control's own spool lead
     * {@code 0.05 / r_i}). The reference is sampled at the forecast time, the slowest control point's dead time
     * ahead; a control with a shorter dead time applies its command {@code D - d} ticks earlier, so it is led that
     * much less. A command holds the actuator for a whole tick: it aims at the middle, half a tick less.
     * Otherwise actuators with different spools or delays would disagree during every collective change: a
     * moment bias.
     */
    static double[] leadTimes(CraftModel model) {
        double[] responses = Tracking.responses(model);
        double[] gains = equalization(model);
        int slowest = model.points().stream().mapToInt(CraftModel.ControlPoint::delayTicks).max().orElse(0);
        double[] result = new double[responses.length];
        for (int control = 0; control < result.length; control++) {
            int delay = model.points().get(control).delayTicks();
            double early = Math.max(0, slowest - Math.max(1, delay)) * 0.05 + 0.025;
            result[control] = 0.05 / (responses[control] * gains[control]) - early;
        }
        return result;
    }

    /** Lead of the delivered-thrust drift: each control's effective spool, {@code 0.05 / (r g)}. */
    static double[] driftLead(CraftModel model) {
        double[] responses = Tracking.responses(model);
        double[] gains = equalization(model);
        double[] result = new double[responses.length];
        for (int control = 0; control < result.length; control++) {
            result[control] = 0.05 / (responses[control] * gains[control]);
        }
        return result;
    }

    /**
     * Spool equalization gains ({@link Allocation#equalize}): every control driving propellers is made to
     * respond like the slowest of them, {@code gain = r_s / r_i}; other controls (flywheels, gas) keep their own
     * response (gain 1). The attitude bandwidth already budgets the slowest spool
     * ({@link FlightLimits#responseSeconds}), so nothing is lost; in exchange a change of the allocated
     * wrench is never delivered first by the fast rotors, which would turn collective changes into moments.
     */
    static double[] equalization(CraftModel model) {
        double[] responses = Tracking.responses(model);
        boolean[] propeller = propellerControls(model);
        double slowest = Double.POSITIVE_INFINITY;
        for (int control = 0; control < responses.length; control++) {
            if (propeller[control]) {
                slowest = Math.min(slowest, responses[control]);
            }
        }
        double[] result = new double[responses.length];
        for (int control = 0; control < responses.length; control++) {
            result[control] = propeller[control] ? slowest / responses[control] : 1;
        }
        return result;
    }

    private static boolean[] propellerControls(CraftModel model) {
        boolean[] result = new boolean[model.points().size()];
        for (var part : model.parts()) {
            if (part instanceof CraftModel.Propeller propeller && propeller.point() >= 0) {
                result[propeller.point()] = true;
            } else if (part instanceof CraftModel.SmartPropeller smart && smart.propeller().point() >= 0) {
                result[smart.propeller().point()] = true;
            }
        }
        for (var part : model.parts()) {
            if (part instanceof CraftModel.Flywheel wheel && wheel.point() >= 0) {
                result[wheel.point()] = false;
            } else if (part instanceof CraftModel.Balloon balloon) {
                for (var gas : balloon.gases()) {
                    for (int control : gas.points()) {
                        result[control] = false;
                    }
                }
            }
        }
        return result;
    }

    /**
     * Pad-carried request: a level, purely vertical force with zero moment and no position hold. {@code source} is
     * null while spooling (support {@code support}); otherwise the mission clock runs and the request is the
     * reference's vertical force and fractions at {@code time} (the forecast time, as airborne), so lift-off hands
     * over to tracking at the same clock without a step. The pad reacts the wrench the actuators deliver
     * (the adapter's pad contact model), not the command, so the same spool-aware feed-forward as airborne applies: every
     * propeller control is equalized to the slowest spool, so the delivered thrusts change together and stay
     * balanced, and the fitted fractions are led along the reference's vertical force by each control's spool.
     */
    static Request carried(CraftModel model, CraftModel.State body, double support, Source source,
                           double time) {
        Vec3 forward = body.world(model.forward()).multiply(1, 0, 1).normalize();
        var attitude = new Quaterniond(body.orientation());
        if (source == null) {
            return new Request(new Vec3(0, support, 0), Vec3.ZERO, null, null, null, null, equalization(model),
                null, null, attitude, forward);
        }
        var reference = source.sample(time);
        double rate = (source.sample(time + WRENCH_STEP).force().y - source.sample(time - WRENCH_STEP).force().y)
            / (2 * WRENCH_STEP);
        Vec3 bodyRate = body.local(new Vec3(0, rate, 0));
        return new Request(new Vec3(0, reference.force().y, 0), Vec3.ZERO, reference.fractions(),
            rates(model, reference), leadTimes(model), new double[] {bodyRate.x, bodyRate.y, bodyRate.z, 0, 0, 0},
            equalization(model), body, driftLead(model), attitude, forward);
    }

    /**
     * Spool support while carried before the mission clock starts: the weight less the correction reserve, held
     * until the slowest actuator has settled within that reserve. The mission then starts from rest at the weight,
     * so the clock start is a step of only the reserve: the actuators cross the weight on the reference's own
     * smooth climb, and their spool mismatch at lift-off stays within the reserve. Null once spooled.
     */
    static Double spool(CraftModel model, FlightPlan plan, Vec3 gravity, State state) {
        double reserve = plan.trimMap().reserve();
        double settle = plan.limits().responseSeconds() * Math.log(1 / reserve);
        if (state.carriedSeconds >= settle) {
            return null;
        }
        return model.mass() * gravity.length() * (1 - reserve);
    }

    /**
     * {@code d(pitch, roll, fraction_i)/d(lateral, longitudinal)} of the zero-torque trim at the reference demand:
     * rows are channels, columns lateral and longitudinal acceleration. From the trim grid's exact interpolant
     * gradient; without a grid, a central difference of the witnessed trim map in lateral acceleration (no
     * longitudinal axis there). Null when no trim is known.
     */
    static double[][] sensitivity(CraftModel model, TrimMap map, Reference.Point reference) {
        Vec3 forward = Trajectory.forward(reference.heading());
        Vec3 right = Trajectory.right(reference.heading());
        double speed = Math.max(0, reference.velocity().dot(forward));
        double vertical = reference.velocity().y;
        double lateral = reference.acceleration().dot(right);
        double longitudinal = reference.acceleration().dot(forward);
        if (map.grid() != null) {
            var sample = map.grid().sample(speed, vertical, lateral, longitudinal);
            if (sample == null) {
                return null;
            }
            double[][] result = new double[sample.values().length][2];
            for (int channel = 0; channel < result.length; channel++) {
                result[channel][0] = sample.gradient()[channel][2];
                result[channel][1] = sample.gradient()[channel][3];
            }
            return result;
        }
        double step = 0.1;
        var low = map.interpolate(speed, vertical, lateral - step);
        var high = map.interpolate(speed, vertical, lateral + step);
        if (low == null || high == null) {
            return null;
        }
        double[] lowValues = channels(model, low);
        double[] highValues = channels(model, high);
        double[][] result = new double[lowValues.length][2];
        for (int channel = 0; channel < result.length; channel++) {
            result[channel][0] = (highValues[channel] - lowValues[channel]) / (2 * step);
        }
        return result;
    }

    private static double[] channels(CraftModel model, TrimMap.Point point) {
        double[] fractions = point.fractions();
        double[] result = new double[2 + fractions.length];
        result[0] = TrimMap.pitch(model, point.orientation());
        result[1] = TrimMap.roll(model, point.orientation());
        System.arraycopy(fractions, 0, result, 2, fractions.length);
        return result;
    }

    /**
     * Reference point for a steady demand: the trim at the kinematics' heading-frame demand (grid interpolant,
     * or the witnessed trim map without a grid), its attitude composed with the heading, the heading rate in body
     * axes, and the required wrench. The feed-forward command equals the fractions (nothing changes).
     */
    static Reference.Point steady(CraftModel model, CraftModel.Environment environment,
                                          TrimMap map, Trajectory.Kinematics kinematics) {
        double[] demand = kinematics.demand()[0];
        double pitch;
        double roll;
        double[] fractions;
        var sample = map.grid() == null ? null
            : map.grid().sample(Math.max(0, demand[0]), demand[1], demand[2], demand[3]);
        if (sample != null) {
            pitch = sample.pitch();
            roll = sample.roll();
            fractions = sample.fractions();
        } else {
            var point = map.interpolate(Math.max(0, demand[0]), demand[1], demand[2]);
            if (point == null) {
                throw new IllegalArgumentException("No trim reference");
            }
            pitch = TrimMap.pitch(model, point.orientation());
            roll = TrimMap.roll(model, point.orientation());
            fractions = point.fractions();
        }
        var dynamics = Reference.dynamics(model, environment, kinematics, pitch, roll, 0, 0, 0, 0);
        return new Reference.Point(kinematics.time(), kinematics.position(), kinematics.velocity(),
            kinematics.acceleration(), kinematics.jerk(), kinematics.heading(), kinematics.headingRate(),
            dynamics.attitude(), dynamics.angularVelocity(), dynamics.angularAcceleration(), dynamics.force(),
            dynamics.torque(), fractions, fractions.clone(), pitch, roll);
    }

    /** Parked runway pose while waiting for clearance; it never asks a fixed wing for a hover trim. */
    static Source parked(CraftModel model, CraftModel.Environment environment, CraftModel.State state) {
        double heading = Trajectory.heading(model, state.orientation());
        var kinematics = new Trajectory.Kinematics(0, state.position(), Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
            Vec3.ZERO, heading, 0, 0);
        var dynamics = Reference.dynamics(model, environment, kinematics, 0, 0, 0, 0, 0, 0);
        return new Source() {
            @Override
            public Reference.Point sample(double time) {
                double[] zero = new double[model.points().size()];
                return new Reference.Point(time, state.position(), Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, heading,
                    0, dynamics.attitude(), Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, zero, zero, 0, 0);
            }

            @Override
            public double duration() {
                return Double.POSITIVE_INFINITY;
            }
        };
    }

    /**
     * Steady procedures (hover hold, velocity hold, orbit) as references for the common tracker. A velocity or
     * orbit leg starts from the aircraft's current velocity and blends into its steady demand with the same
     * septic smoothstep the planned primitives use ({@link Trajectory#step}), over a ramp sized by the
     * mission's acceleration and jerk limits ({@link #rampTime}). A step in the reference velocity demands an
     * unbounded acceleration: the position reference runs away from the aircraft and the error alone commands
     * the full correction tilt, until the deviation guard gives up the leg.
     */
    static final class Steady implements Source {
        enum Kind { HOLD, VELOCITY, ORBIT }

        private final CraftModel model;
        private final CraftModel.Environment environment;
        private final TrimMap map;
        private final Kind kind;
        private final Vec3 origin;
        private final Vec3 initial;
        private final Vec3 velocity;
        private final double heading;
        private final double radius;
        private final double speed;
        private final double angle;
        private final double ramp;

        private Steady(CraftModel model, CraftModel.Environment environment, TrimMap map, Kind kind,
                       Vec3 origin, Vec3 initial, Vec3 velocity, double heading, double radius, double speed,
                       double angle, double ramp) {
            this.model = model;
            this.environment = environment;
            this.map = map;
            this.kind = kind;
            this.origin = origin;
            this.initial = initial;
            this.velocity = velocity;
            this.heading = heading;
            this.radius = radius;
            this.speed = speed;
            this.angle = angle;
            this.ramp = ramp;
        }

        /** Hold a position at a fixed heading. */
        static Steady hold(CraftModel model, CraftModel.Environment environment, TrimMap map,
                           Vec3 position, double heading) {
            return new Steady(model, environment, map, Kind.HOLD, position, Vec3.ZERO, Vec3.ZERO, heading, 0, 0, 0,
                0);
        }

        /** A constant world velocity from {@code origin} at a fixed heading, already flown at that velocity. */
        static Steady velocity(CraftModel model, CraftModel.Environment environment, TrimMap map,
                               Vec3 origin, Vec3 velocity, double heading) {
            return new Steady(model, environment, map, Kind.VELOCITY, origin, velocity, velocity, heading, 0, 0, 0,
                0);
        }

        /**
         * A constant world velocity from {@code origin} at a fixed heading, entered from the current velocity
         * {@code initial} within the mission {@code limits}.
         */
        static Steady velocity(CraftModel model, CraftModel.Environment environment, TrimMap map,
                               Vec3 origin, Vec3 initial, Vec3 velocity, double heading,
                               ManeuverLimits limits) {
            Vec3 change = velocity.subtract(initial);
            return new Steady(model, environment, map, Kind.VELOCITY, origin, initial, velocity, heading, 0, 0, 0,
                rampTime(change.horizontalDistance(), Math.abs(change.y), limits));
        }

        /**
         * A coordinated level circle about {@code center} at its height, entered at the point nearest
         * {@code from}, turning from +x toward +z (heading decreases at speed/radius), heading along the tangent.
         * The speed ramps up from rest within the mission {@code limits}, the heading rate with it.
         */
        static Steady orbit(CraftModel model, CraftModel.Environment environment, TrimMap map,
                            Vec3 center, double radius, double speed, Vec3 from, ManeuverLimits limits) {
            Vec3 offset = from.subtract(center).multiply(1, 0, 1);
            double angle = offset.lengthSqr() < 1.0e-12 ? 0 : Math.atan2(offset.z, offset.x);
            return new Steady(model, environment, map, Kind.ORBIT, center, Vec3.ZERO, Vec3.ZERO, 0, radius, speed,
                angle, orbitRamp(speed, radius, limits));
        }

        /** Enter a holding circle at flying speed, tangent to the measured heading. */
        static Steady airborneOrbit(CraftModel model, CraftModel.Environment environment, TrimMap map,
                                    CraftModel.State current, double speed, double radius) {
            double heading = Trajectory.heading(model, current.orientation());
            Vec3 center = current.position().add(Trajectory.right(heading).scale(radius));
            Vec3 offset = current.position().subtract(center);
            return new Steady(model, environment, map, Kind.ORBIT, center, Vec3.ZERO, Vec3.ZERO, heading,
                radius, speed, Math.atan2(offset.z, offset.x), 0);
        }

        /**
         * Ramp time of an orbit's speed from rest. The heading follows the tangent, so its rate ramps with the
         * speed to {@code speed / radius}, within the yaw acceleration limit too.
         */
        static double orbitRamp(double speed, double radius, ManeuverLimits limits) {
            return Math.max(rampTime(speed, 0, limits),
                Trajectory.PEAK_RATE * speed / radius / limits.yawAcceleration());
        }

        /**
         * Smoothstep ramp time for a velocity change, sized as the mission ramps are: the peak acceleration
         * within the horizontal (forward, braking and lateral) and vertical limits, the peak jerk within the jerk
         * limit. Zero without a change.
         */
        static double rampTime(double horizontal, double vertical, ManeuverLimits limits) {
            double change = Math.hypot(horizontal, vertical);
            if (change < 1.0e-9) {
                return 0;
            }
            double time = Math.max(Trajectory.PEAK_RATE * horizontal
                    / Math.min(limits.acceleration(), limits.lateralAcceleration()),
                Trajectory.PEAK_RATE * vertical / limits.verticalAcceleration());
            time = Math.max(time, Math.sqrt(Trajectory.PEAK_ACCELERATION * change / limits.jerk()));
            return Math.max(ManeuverLimits.MINIMUM_DURATION, time);
        }

        @Override
        public double duration() {
            return Double.POSITIVE_INFINITY;
        }

        @Override
        public Reference.Point sample(double time) {
            return steady(model, environment, map, kinematics(time));
        }

        Trajectory.Kinematics kinematics(double time) {
            return switch (kind) {
                case HOLD -> new Trajectory.Kinematics(time, origin, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
                    Vec3.ZERO, heading, 0, 0);
                case VELOCITY -> velocity(Math.max(0, time));
                case ORBIT -> orbit(Math.max(0, time));
            };
        }

        private Trajectory.Kinematics velocity(double time) {
            if (time >= ramp) {
                Vec3 ramped = initial.add(velocity).scale(ramp / 2);
                return new Trajectory.Kinematics(time, origin.add(ramped).add(velocity.scale(time - ramp)),
                    velocity, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, heading, 0, 0);
            }
            double u = time / ramp;
            Vec3 change = velocity.subtract(initial);
            return new Trajectory.Kinematics(time,
                origin.add(initial.scale(time)).add(change.scale(ramp * Trajectory.integral(u))),
                initial.add(change.scale(Trajectory.step(u, 0))),
                change.scale(Trajectory.step(u, 1) / ramp),
                change.scale(Trajectory.step(u, 2) / (ramp * ramp)),
                change.scale(Trajectory.step(u, 3) / (ramp * ramp * ramp)), heading, 0, 0);
        }

        /**
         * The circle at the ramped speed s, with t the tangent and r the outward radial: velocity s t,
         * acceleration s' t - s^2/R r, jerk (s'' - s^3/R^2) t - 3 s s'/R r, and snap
         * (s''' - 6 s^2 s'/R^2) t + (s^4/R^3 - 4 s s''/R - 3 s'^2/R) r.
         */
        private Trajectory.Kinematics orbit(double time) {
            double distance;
            double[] s = new double[4];
            if (time >= ramp) {
                distance = speed * (time - ramp / 2);
                s[0] = speed;
            } else {
                double u = time / ramp;
                distance = speed * ramp * Trajectory.integral(u);
                for (int order = 0; order < 4; order++) {
                    s[order] = speed * Trajectory.step(u, order) / Math.pow(ramp, order);
                }
            }
            double theta = angle + distance / radius;
            Vec3 radial = new Vec3(Math.cos(theta), 0, Math.sin(theta));
            Vec3 tangent = new Vec3(-radial.z, 0, radial.x);
            double square = radius * radius;
            return new Trajectory.Kinematics(time, origin.add(radial.scale(radius)), tangent.scale(s[0]),
                tangent.scale(s[1]).add(radial.scale(-s[0] * s[0] / radius)),
                tangent.scale(s[2] - s[0] * s[0] * s[0] / square).add(radial.scale(-3 * s[0] * s[1] / radius)),
                tangent.scale(s[3] - 6 * s[0] * s[0] * s[1] / square).add(radial.scale(
                    s[0] * s[0] * s[0] * s[0] / (square * radius) - 4 * s[0] * s[2] / radius
                        - 3 * s[1] * s[1] / radius)),
                Trajectory.heading(tangent), -s[0] / radius, -s[1] / radius);
        }
    }
}
