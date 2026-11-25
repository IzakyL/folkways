package io.github.izakyl.folkways.core.solve.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static io.github.izakyl.folkways.core.solve.control.Crafts.environment;
import static io.github.izakyl.folkways.core.solve.control.Crafts.model;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class LinearizationTest {

    private static final double TOLERANCE = 1e-5;
    private static final int WRENCH = Linearization.LAYOUT.disturbances();

    private static double[] unitWrench() {
        double[] wrench = new double[WRENCH];
        Arrays.fill(wrench, 1); // Unit force/torque probes.
        return wrench;
    }

    @Test
    public void tickLinearizationPredictsSmallSteps() {
        var model = model(true);
        var rest = CraftModel.State.rest(Vec3.ZERO);
        double[] fractions = new double[model.points().size()];
        Arrays.fill(fractions, 0.5);
        var mapping = new Linearization.Mapping(model, environment(), rest, fractions, 0, 0);
        double[] half = new double[mapping.size()];
        Arrays.fill(half, 1.0e-3); // Finite-difference halfwidth for this local numerical consistency test.
        double[] control = new double[fractions.length];
        Arrays.fill(control, 1.0 / 15); // One redstone level.
        var synthesis = new Linearization.Synthesis(mapping, half, control, unitWrench());
        while (!synthesis.step()) {
            // One numerical derivative per work item.
        }
        var linear = synthesis.result();
        assertEquals("rigid-body layout", Linearization.LAYOUT.states() + model.parts().size(), linear.a().length);
        double[] error = new double[mapping.size()];
        double[] delta = new double[fractions.length];
        for (int axis = 0; axis < error.length; axis++) {
            error[axis] = (axis % 2 == 0 ? 1 : -1) * 1.0e-6; // Small-step derivative check, below the halfwidth.
        }
        for (int input = 0; input < delta.length; input++) {
            delta[input] = (input % 2 == 0 ? 1 : -1) * 1.0e-6;
            fractions[input] += delta[input];
        }
        double[] actual = mapping.apply(error, fractions, new double[WRENCH]);
        double[] prediction = Linear.multiply(linear.a(), error);
        double[] command = Linear.multiply(linear.b(), delta);
        for (int axis = 0; axis < actual.length; axis++) {
            assertEquals("single-tick linear prediction at coordinate " + axis, 0,
                actual[axis] - prediction[axis] - command[axis], 1.0e-8);
        }
        // At integer levels, the continuous entry must be the original tick, including its spool update.
        int[] levels = new int[fractions.length];
        Arrays.fill(levels, 7);
        Arrays.fill(fractions, 7 / 15.0);
        var discrete = model.tick(new CraftModel.Simulation(rest, model.initial()), levels, environment());
        var continuous = model.tickContinuous(rest, model.initial(), fractions, environment());
        assertEquals("same tick map", 0,
            discrete.state().position().distanceTo(continuous.state().position()), TOLERANCE);
        // A certified history halfwidth may cross 0/1 even though every stored command is a legal level.
        Arrays.fill(fractions, ClosedLoop.HALF_LEVEL);
        int[] chains = new int[fractions.length];
        Arrays.fill(chains, 1);
        var delayed = new Linearization.Mapping(model, environment(), rest, fractions, 0, 0, chains, 1);
        double[] wide = new double[delayed.size()];
        Arrays.fill(wide, 1.0e-3); // Same small physical-state probe as above.
        Arrays.fill(wide, wide.length - fractions.length, wide.length, 1); // Entire physical command history range.
        var bounded = new Linearization.Synthesis(delayed, wide, control, unitWrench());
        while (!bounded.step()) {
            // Probe the legal intersection; the enclosing certificate box itself is retained.
        }
        for (double[] row : bounded.result().a()) {
            assertTrue("bounded history derivatives are finite", Arrays.stream(row).allMatch(Double::isFinite));
        }
        assertEquals("history certificate width is retained", 1,
            bounded.result().halfWidth()[wide.length - 1], TOLERANCE);
    }

    @Test
    public void roundedLevelProbesRespectTransmissionKink() {
        var model = model(true);
        var rest = CraftModel.State.rest(Vec3.ZERO);
        double[] fractions = new double[model.points().size()];
        double[] reserve = new double[fractions.length];
        Arrays.fill(reserve, ClosedLoop.HALF_LEVEL);
        for (double fraction : new double[] {13.5 / 15, Math.nextUp(9.0 / 15)}) {
            Arrays.fill(fractions, fraction);
            for (boolean delayed : new boolean[] {false, true}) {
                int[] chains = new int[fractions.length];
                Arrays.fill(chains, delayed ? 1 : 0);
                var mapping = new Linearization.Mapping(model, environment(), rest, fractions, 0, 0, chains,
                    delayed ? 1 : 0);
                double[] half = new double[mapping.size()];
                Arrays.fill(half, 1.0e-3); // Small physical-state derivative probe.
                int history = Linearization.LAYOUT.states() + model.parts().size();
                if (delayed) {
                    Arrays.fill(half, history, half.length, 1.0 / 15);
                }
                var synthesis = new Linearization.Synthesis(mapping, half, reserve, unitWrench())
                    .roundedInputs(reserve);
                while (!synthesis.step()) {
                    // These rounded intervals contain only ordinary levels; full input is unreachable.
                }
                var result = synthesis.result();
                for (int input = 0; input < fractions.length; input++) {
                    var propeller = (CraftModel.Propeller) model.parts().get(input);
                    double expected = propeller.response() * CraftPhysics.angular(propeller.fullRpm()) * 15 / 16;
                    int state = Linearization.LAYOUT.states() + input;
                    if (delayed) {
                        assertEquals("integer history below full-input kink", expected,
                            result.a()[state][history + input], TOLERANCE);
                        assertEquals("history enclosure is retained", 1.0 / 15,
                            result.halfWidth()[history + input], TOLERANCE);
                    } else {
                        assertEquals("lower reachable rounded level", expected, result.minus()[state][input],
                            TOLERANCE);
                        assertEquals("upper reachable rounded level", expected, result.plus()[state][input],
                            TOLERANCE);
                    }
                }
            }
        }
    }

    @Test
    public void disturbanceObserverRecoversInjectedWrench() {
        var model = model(true);
        var rest = CraftModel.State.rest(Vec3.ZERO);
        double[] fractions = new double[model.points().size()];
        // Zero rotor targets isolate the six world-force/body-torque channels from attitude feedback.
        double[][] plant = Linear.identity(WRENCH);
        double[][] input = new double[WRENCH][fractions.length];
        double[][] injection = new double[WRENCH][WRENCH];
        var baseline = model.tickContinuous(rest, model.targetsContinuous(fractions, rest), fractions, environment());
        for (int axis = 0; axis < WRENCH; axis++) {
            double[] w = new double[WRENCH];
            w[axis] = 1; // Unit force or torque gives a derivative in the corresponding wrench coordinate.
            var applied = model.tickContinuous(rest, model.targetsContinuous(fractions, rest), fractions,
                environment(), new CraftModel.Wrench(new Vec3(w[0], w[1], w[2]), new Vec3(w[3], w[4], w[5])));
            Vec3 v = applied.state().velocity().subtract(baseline.state().velocity());
            Vec3 omega = applied.state().angularVelocity().subtract(baseline.state().angularVelocity());
            double[] column = {v.x, v.y, v.z, omega.x, omega.y, omega.z};
            for (int row = 0; row < injection.length; row++) {
                injection[row][axis] = column[row];
            }
        }
        double[] process = new double[WRENCH];
        double[] noise = new double[WRENCH];
        double[] bounds = new double[WRENCH];
        Arrays.fill(process, Math.sqrt(Math.ulp(1.0))); // Floating-point process scale.
        Arrays.fill(noise, Math.sqrt(Math.ulp(1.0))); // Floating-point measurement scale.
        Arrays.fill(bounds, 1); // The test certifies a unit box of unknown force and torque.
        var synthesis = new DisturbanceObserver.Synthesis(plant, input, injection, Linear.identity(WRENCH), process,
            bounds, noise);
        while (!synthesis.step()) {
            // Dual Riccati problem for the augmented constant-wrench model.
        }
        var observer = synthesis.result();
        assertNotNull("observer synthesis: " + synthesis.failure(), observer);
        double[][] closed = observer.errorDynamics();
        var lyapunov = new Riccati.Stein(closed, Linear.identity(closed.length));
        while (!lyapunov.step()) {
            // Frozen observer-error certificate for this fixed node.
        }
        assertNotNull("observer error dynamics contract", lyapunov.result());
        double[] errorBounds = new double[closed.length];
        System.arraycopy(process, 0, errorBounds, 0, process.length);
        System.arraycopy(bounds, 0, errorBounds, process.length, bounds.length);
        var certificate = ClosedLoop.certify(lyapunov.result(), new double[1][closed.length],
            List.of(new ClosedLoop.Variant(closed, new double[closed.length][1], new double[1][closed.length])),
            Linear.identity(closed.length), errorBounds, Linear.identity(closed.length));
        double[] injected = {0.1, -0.2, 0.3, -0.1, 0.2, -0.3}; // Strictly inside the declared unit wrench box.
        var actual = new CraftModel.Simulation(rest, model.targetsContinuous(fractions, rest));
        var nominal = new CraftModel.Simulation(rest, model.targetsContinuous(fractions, rest));
        double[] measured = new double[WRENCH];
        var unknown = new CraftModel.Wrench(new Vec3(injected[0], injected[1], injected[2]),
            new Vec3(injected[3], injected[4], injected[5]));
        // One second of model ticks.
        for (int tick = 0; tick < 20; tick++) {
            observer.update(measured, new double[fractions.length]);
            actual = model.tickContinuous(actual.state(), actual.actuators(), fractions, environment(), unknown);
            nominal = model.tickContinuous(nominal.state(), nominal.actuators(), fractions, environment());
            Vec3 velocity = actual.state().velocity().subtract(nominal.state().velocity());
            Vec3 angular = actual.state().angularVelocity().subtract(nominal.state().angularVelocity());
            measured = new double[] {velocity.x, velocity.y, velocity.z, angular.x, angular.y, angular.z};
        }
        double[] estimate = observer.state();
        double[] estimationError = new double[estimate.length];
        for (int axis = 0; axis < measured.length; axis++) {
            estimationError[axis] = measured[axis] - estimate[axis];
            estimationError[measured.length + axis] = injected[axis] - estimate[measured.length + axis];
        }
        for (int axis = 0; axis < estimationError.length; axis++) {
            assertTrue("observer error inside peak-to-peak bound on coordinate " + axis,
                Math.abs(estimationError[axis]) <= certificate.sigma()[axis]);
        }
        double[] recovered = observer.disturbance();
        for (int axis = 0; axis < recovered.length; axis++) {
            assertEquals("unknown wrench coordinate " + axis, injected[axis], recovered[axis], TOLERANCE);
            assertTrue("estimated disturbance inside certified box", Math.abs(recovered[axis]) < bounds[axis]);
        }
    }

    @Test
    public void parallelResponseTimeSetsBrysonWidths() {
        var model = Crafts.generated(5);
        var environment = new CraftModel.Environment(pos -> new Vec3(0, -11, 0), pos -> 1, 2, (double) 0.09f);
        var body = CraftModel.State.rest(Vec3.ZERO);
        double[] fractions = new double[model.points().size()];
        Arrays.fill(fractions, 0.5);
        int[] chains = model.points().stream().mapToInt(CraftModel.ControlPoint::delayTicks).toArray();
        int size = Linearization.LAYOUT.states() + model.parts().stream().mapToInt(part -> part.initial().length).sum()
            + Arrays.stream(chains).sum();
        var settings = Envelope.Settings.defaults();
        double[] allowed = GainSchedule.widths(model, body, fractions, environment, settings, size, chains, 0, 0);
        double slowest = 0;
        for (double response : Tracking.responses(model)) {
            slowest = Math.max(slowest, -Linearization.TICK / Math.log1p(-response));
        }
        double tau = (Arrays.stream(chains).max().orElse(0) + 1) * Linearization.TICK + slowest;
        assertEquals("parallel maximum delay plus slowest participating spool sets Bryson velocity",
            settings.clearance() / tau, allowed[3], Math.ulp((float) allowed[3]));
        var parts = new ArrayList<>(model.parts());
        parts.add(new CraftModel.Propeller(BlockPos.ZERO, Vec3.ZERO, new Vec3(0, 1, 0), -1, 0, 100, 0, -1,
            1 / 1024.0, 0, 1)); // Fixed RPM: an arbitrarily slow passive state must not set a control timescale.
        var points = new ArrayList<>(model.points());
        points.add(new CraftModel.ControlPoint(BlockPos.ZERO, BlockPos.ZERO, CraftModel.Channel.PROPELLERS, 100));
        var passive = new CraftModel(model.mass(), model.center(), model.inertia(), model.size(), model.forward(),
            points, parts);
        fractions = Arrays.copyOf(fractions, fractions.length + 1);
        fractions[fractions.length - 1] = 0.5;
        chains = Arrays.copyOf(chains, chains.length + 1);
        chains[chains.length - 1] = 100;
        double[] unchanged = GainSchedule.widths(passive, body, fractions, environment, settings, size + 101, chains,
            0, 0);
        assertEquals("unused control and passive spool do not slow the node", allowed[3], unchanged[3], 0);
        for (int axis = 0; axis < 3; axis++) {
            assertEquals("angular velocity is its attitude allowance divided by the same response time",
                allowed[6 + axis] / tau, allowed[9 + axis], Math.ulp((float) allowed[9 + axis]));
        }
    }
}
