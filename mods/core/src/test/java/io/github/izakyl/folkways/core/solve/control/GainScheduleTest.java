package io.github.izakyl.folkways.core.solve.control;

import java.util.Arrays;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static io.github.izakyl.folkways.core.solve.control.Crafts.environment;
import static io.github.izakyl.folkways.core.solve.control.Crafts.model;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class GainScheduleTest {

    /** The small offline survey settings of the original envelope tests: 4 blocks/s, 100-tick horizon. */
    private static final Envelope.Settings SURVEY = new Envelope.Settings(1.5, 2, 16, 15, 30, 4, 100, 0.01);

    private static TrimSolve.Solution hoverTrim(CraftModel model, CraftModel.Environment environment, Vec3 origin) {
        var solve = new TrimSolve(model, environment, Envelope.Settings.defaults(), origin,
            TrimSolve.Demand.of(new double[TrimGrid.AXES]), null).derivatives().admission();
        while (!solve.step()) {
            // Cold hover trim on the synthetic model.
        }
        assertNotNull("hover trim: " + solve.diagnostics(), solve.solution());
        assertTrue("hover trim keeps its reserve: " + solve.diagnostics(), solve.solution().admitted());
        return solve.solution();
    }

    /**
     * The numerical half of the original native-rotor node test, on the synthetic quadrotor: linearize the delayed
     * tick map at the hover trim, solve the DARE with Bryson costs from the node's own widths, and fly the
     * quantized nonlinear model back from a one-level position offset.
     */
    @Test
    public void hoverNodeStabilizesNonlinearModel() {
        var model = model(true);
        var env = environment();
        var origin = Vec3.ZERO;
        var trim = hoverTrim(model, env, origin);
        var nominal = new CraftModel.State(origin, trim.orientation(model.forward()), Vec3.ZERO, Vec3.ZERO);
        double[] fractions = trim.fractions();
        int[] chains = model.points().stream().mapToInt(point -> Math.max(0, point.delayTicks())).toArray();
        var mapping = new Linearization.Mapping(model, env, nominal, fractions, Trajectory.heading(model.forward()),
            0, chains, 0);
        double[] allowed = GainSchedule.widths(model, nominal, fractions, env, Envelope.Settings.defaults(),
            mapping.size(), chains, trim.pitch(), trim.roll());
        double[] delta = new double[fractions.length];
        Arrays.fill(delta, ClosedLoop.HALF_LEVEL);
        double[] wrench = new double[Linearization.LAYOUT.disturbances()];
        Arrays.fill(wrench, 1);
        var linearization = new Linearization.Synthesis(mapping, allowed, delta, wrench);
        while (!linearization.step()) {
            // One numerical derivative per work item.
        }
        var plant = linearization.result();
        double[][] q = new double[allowed.length][allowed.length];
        double[][] r = new double[fractions.length][fractions.length];
        for (int axis = 0; axis < allowed.length; axis++) {
            q[axis][axis] = 1 / (allowed[axis] * allowed[axis]);
        }
        for (int input = 0; input < fractions.length; input++) {
            r[input][input] = 1 / Math.pow(Math.min(fractions[input], 1 - fractions[input]), 2);
        }
        var synthesis = new Riccati.Synthesis(plant.a(), plant.b(), q, r);
        while (!synthesis.step()) {
            // The same model, widths and Bryson costs as offline synthesis.
        }
        assertNotNull("hover DARE: " + synthesis.failure(), synthesis.result());
        var policy = synthesis.result();
        double[][] closed = Linear.add(plant.a(), Linear.multiply(plant.b(), policy.k()), -1);
        double[] linear = new double[allowed.length];
        linear[0] = allowed[0] / 15; // One level's fraction of the permitted position error.
        var simulation = new CraftModel.Simulation(new CraftModel.State(
            nominal.position().add(Trajectory.right(Trajectory.heading(model.forward())).scale(linear[0])),
            nominal.orientation(), Vec3.ZERO, Vec3.ZERO), model.targetsContinuous(fractions, nominal));
        double[] carry = new double[fractions.length];
        double initial = linear[0];
        for (int tick = 0; tick < 4000; tick++) { // 200 seconds of quantized nonlinear ticks.
            double[] error = mapping.error(simulation);
            double[] feedback = Linear.multiply(policy.k(), error);
            int[] command = new int[fractions.length];
            for (int input = 0; input < fractions.length; input++) {
                double level = 15 * (fractions[input] - feedback[input]) + carry[input];
                command[input] = (int) Math.clamp(Math.round(level), 0, 15);
                carry[input] = level - command[input];
            }
            simulation = model.tick(simulation, command, env);
            linear = Linear.multiply(closed, linear);
        }
        double position = simulation.state().position().distanceTo(nominal.position());
        assertTrue("quantized nonlinear tick closes the initial position error: " + position, position < initial);
        assertTrue("nonlinear node settles below 0.5 m/s", simulation.state().velocity().length() < 0.5);
        assertTrue("linear node closes the initial position error", Math.abs(linear[0]) < initial);
        double[] lower = delta.clone();
        lower[0] = fractions[0] + ClosedLoop.HALF_LEVEL;
        var bounded = new TrimSolve(model, env, Envelope.Settings.defaults(), nominal.position(),
            TrimSolve.Demand.of(new double[TrimGrid.AXES]), new TrimSolve.Guess(trim.pitch(), trim.roll(), fractions))
            .fractionBounds(lower, delta).derivatives();
        while (!bounded.step()) {
            // Exercise optimization against an active bound, not merely final admission.
        }
        assertTrue("retrim optimizes inside the shifted fraction bounds: " + bounded.diagnostics(),
            bounded.solution() != null && bounded.solution().admitted());
        assertTrue("the bounded trim respects its lower bound", bounded.solution().fractions()[0] >= lower[0]);
    }

    /**
     * The trim-grid half of the original node test, offline: survey the hover slice of the trim grid (speed axis
     * {0}) on the synthetic quadrotor, then write a bounded retrim back into the grid. The gain schedule synthesis
     * over that grid is calibration-scale work (minutes even for the hover slice) and is not run here.
     */
    @Test
    public void surveyedGridTakesBoundedRetrim() {
        var model = model(true);
        var env = environment();
        var origin = Vec3.ZERO;
        var survey = new TrimGrid.Survey(model, origin, env, SURVEY, new double[] {0});
        while (!survey.step()) {
            // Offline trim survey.
        }
        var grid = survey.result();
        assertNotNull("trim grid: " + survey.diagnostics(), grid);
        var trim = grid.sample(0, 0, 0, 0);
        double[] fractions = trim.fractions();
        double[] delta = new double[fractions.length];
        Arrays.fill(delta, ClosedLoop.HALF_LEVEL);
        double[] lower = delta.clone();
        lower[0] = fractions[0] + ClosedLoop.HALF_LEVEL;
        var bounded = new TrimSolve(model, env, SURVEY, origin, TrimSolve.Demand.of(new double[TrimGrid.AXES]),
            new TrimSolve.Guess(trim.pitch(), trim.roll(), fractions)).fractionBounds(lower, delta).derivatives();
        while (!bounded.step()) {
            // Retrim against an active bound.
        }
        assertTrue("bounded retrim: " + bounded.diagnostics(),
            bounded.solution() != null && bounded.solution().admitted());
        int hover = -1;
        for (int node = 0; node < grid.size(); node++) {
            if (Arrays.stream(grid.coordinates(node)).allMatch(value -> value == 0)) {
                hover = node;
                break;
            }
        }
        assertTrue("grid has a hover node", hover >= 0);
        var updated = grid.retrimmed(Map.of(hover, bounded.solution()));
        assertTrue("the final bounded trim is written back to TrimGrid",
            updated.sample(0, 0, 0, 0).fractions()[0] >= lower[0]);
    }
}
