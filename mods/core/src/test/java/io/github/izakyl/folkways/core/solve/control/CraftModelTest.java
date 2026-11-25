package io.github.izakyl.folkways.core.solve.control;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.junit.Test;

import static io.github.izakyl.folkways.core.solve.control.Crafts.environment;
import static io.github.izakyl.folkways.core.solve.control.Crafts.model;
import static org.junit.Assert.assertEquals;

public class CraftModelTest {

    private static final double TOLERANCE = 1e-5;

    @Test
    public void sourceEquations() {
        assertEquals("stopped transmission", 0, CraftPhysics.transmission(0), TOLERANCE);
        assertEquals("first transmission step", 1 / 16.0, CraftPhysics.transmission(1), TOLERANCE);
        assertEquals("last fractional step", 14 / 16.0, CraftPhysics.transmission(14), TOLERANCE);
        assertEquals("full transmission step, missing 15/16", 1, CraftPhysics.transmission(15), TOLERANCE);
        assertEquals("small rotor dynamics", 4.5,
            CraftPhysics.chase(0, CraftPhysics.angular(100), 0.15), TOLERANCE);
        assertEquals("static thrust", -100, CraftPhysics.propeller(30, 1, 1, 0.1, 0, 1), TOLERANCE);
        assertEquals("airflow and pressure", -25, CraftPhysics.propeller(30, 1, 1, 0.1, -5, 0.5), TOLERANCE);
        assertEquals("airflow clamp", 0, CraftPhysics.propeller(30, 1, 1, 0.1, -20, 1), TOLERANCE);
        assertEquals("gas filling", 5, CraftPhysics.gas(0, 100, 1000, 20, 40, 0, 0), TOLERANCE);
        assertEquals("gas emptying", 97.5, CraftPhysics.gas(100, 0, 1000, 20, 40, 0, 0), TOLERANCE);
        Vec3 sail = CraftPhysics.sail(new Vec3(10, 0, 0), new Vec3(0, -1, 0), 0.75, 0.068882026, 0.475, 1, 0.025);
        assertEquals("directionless sail drag", -0.68882026, sail.x, TOLERANCE);
        assertEquals("linear-speed Sable lift", 4.75, sail.y, TOLERANCE);
        Vec3 diagonal = CraftPhysics.sail(new Vec3(10, 2, 0), new Vec3(0, -1, 0), 0.75, 0, 0.475, 1, 0.025);
        assertEquals("Sable's dt-containing parallel drag must remain in the lift expression",
            -1.5 + Math.sqrt(100 + 1.9625 * 1.9625) * 0.475, diagonal.y, TOLERANCE);
    }

    @Test
    public void pointWrenchAndForwardSimulation() {
        CraftModel model = model(true);
        var state = CraftModel.State.rest(Vec3.ZERO);
        int[] inputs = {15, 0, 0, 0, 0, 0};
        var wrench = model.wrench(state, model.targets(inputs), environment());
        assertEquals("single rotor thrust", 10, wrench.force().y, TOLERANCE);
        assertEquals("roll point moment", 10, wrench.torque().x, TOLERANCE);
        assertEquals("pitch point moment", -10, wrench.torque().z, TOLERANCE);
        assertEquals("no rotor-axis reaction torque", 0, wrench.torque().y, TOLERANCE);
        var freefall = new CraftModel.Simulation(state, model.initial());
        freefall = model.tick(freefall, new int[6], environment());
        assertEquals("dimension gravity and 0.05 second tick", -0.05, freefall.state().velocity().y, TOLERANCE);
        assertEquals("two semi-implicit substeps", -0.001875, freefall.state().position().y, TOLERANCE);
        var spool = model.tick(new CraftModel.Simulation(state, model.initial()), inputs, environment());
        assertEquals("one-tick measurement includes the first actuator response", 0.45,
            spool.actuators().getFirst()[0], TOLERANCE);
        spool = model.tick(spool, inputs, environment());
        assertEquals("spool advances once per game tick, not per substep", 0.8325,
            spool.actuators().getFirst()[0], TOLERANCE);
    }

    @Test
    public void smartPropellerUsesSourceHingeAxis() {
        var propeller = new CraftModel.Propeller(BlockPos.ZERO, Vec3.ZERO, new Vec3(0, 1, 0),
            -1, 0, 10, 3, 1, 0.15, 1, 10);
        var smart = new CraftModel.SmartPropeller(propeller, false, false, 0);
        var state = new CraftModel.State(Vec3.ZERO, new Quaterniond().rotateZ(Math.toRadians(20)),
            Vec3.ZERO, Vec3.ZERO);
        var target = smart.steadyTargets(new int[0], state);
        assertEquals("source matrix hinge angle for the X axis", 20, target[1], TOLERANCE);
        var force = smart.wrench(state, target, environment(), 0.025).force();
        assertEquals("X-axis smart propeller rotates about south, compensating roll", 0, state.world(force).x,
            TOLERANCE);
        assertEquals("source thrust sign and tilt", -10, state.world(force).y, TOLERANCE);
    }

    @Test
    public void balloonCapacityAndGradientTorque() {
        var gas = new CraftModel.Gas(20, 2, 20, 40, 0, 0, 0, new int[] {0}, new double[] {200});
        var balloon = new CraftModel.Balloon(BlockPos.ZERO, new Vec3(1, 0, 0), new Matrix3d(),
            100, false, List.of(gas));
        assertEquals("capacity saturation", 100, balloon.targets(new int[] {15})[0], TOLERANCE);
        assertEquals("gas dynamics", 5, balloon.advance(new double[] {0}, new double[] {100})[0], TOLERANCE);
        var env = new CraftModel.Environment(pos -> new Vec3(0, -1, 0), pos -> 1 + pos.z * 0.1, 2, 0);
        var wrench = balloon.wrench(CraftModel.State.rest(Vec3.ZERO), new double[] {20}, env, 0.025);
        assertEquals("buoyancy", 40, wrench.force().y, TOLERANCE);
        assertEquals("buoyancy arm", 40, wrench.torque().z, TOLERANCE);
        assertEquals("pressure gradient covariance moment", -0.04, wrench.torque().x, TOLERANCE);
    }
}
