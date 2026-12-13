package io.github.izakyl.folkways.core.solve.control;

import io.github.izakyl.folkways.core.solve.control.CraftModel.State;
import io.github.izakyl.folkways.core.solve.control.CraftModel.Wrench;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AirshipPilotTest {
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);
    private static final Vec3 GRAVITY = new Vec3(0, -10, 0);
    private static final List<Wrench> DRIVES = List.of(
        new Wrench(new Vec3(0, 15, 0), Vec3.ZERO),
        new Wrench(new Vec3(2, 0, 0), Vec3.ZERO),
        new Wrench(new Vec3(-2, 0, 0), Vec3.ZERO),
        new Wrench(SOUTH.scale(2), new Vec3(0, 2, 0)),
        new Wrench(SOUTH.scale(2), new Vec3(0, -2, 0)),
        new Wrench(SOUTH.scale(-2), new Vec3(0, 2, 0)),
        new Wrench(SOUTH.scale(-2), new Vec3(0, -2, 0)));

    private static AirshipPilot pilot(double mass, List<Wrench> drives) {
        return new AirshipPilot(mass, new Matrix3d(), SOUTH, drives);
    }

    @Test
    public void rejectsInsufficientLiftAndMissingReverseThrust() {
        assertTrue(pilot(1, DRIVES).ready(10));
        assertFalse(pilot(2, DRIVES).ready(10));
        assertFalse(pilot(1, DRIVES.subList(0, 5)).ready(10));
    }

    @Test
    public void tracksVelocityThenBrakesAndHoldsWorldPoint() {
        var pilot = pilot(1, DRIVES);
        State state = State.rest(Vec3.ZERO);
        Vec3 destination = new Vec3(12, 4, -5);
        for (int tick = 0; tick < 800; tick++) {
            var target = tick < 100 ? new AirshipPilot.Target(SOUTH, true, 0)
                : new AirshipPilot.Target(destination, false, 0);
            double[] outputs = pilot.step(state, target, GRAVITY);
            Vec3 force = GRAVITY;
            for (int i = 0; i < outputs.length; i++) {
                assertTrue(outputs[i] >= 0 && outputs[i] <= 1);
                force = force.add(DRIVES.get(i).force().scale(outputs[i]));
            }
            Vec3 velocity = state.velocity().add(force.scale(.05));
            state = new State(state.position().add(velocity.scale(.05)), new Quaterniond(), velocity, Vec3.ZERO);
            if (tick == 99) {
                assertTrue(velocity.distanceTo(SOUTH) < .01);
            }
        }
        assertTrue(state.position().distanceTo(destination) < .01);
        assertTrue(state.velocity().length() < .01);
    }

    @Test
    public void headingCrossesNorthByShortestTurn() {
        var state = new State(Vec3.ZERO, new Quaterniond().rotateY(Math.toRadians(-179)), Vec3.ZERO, Vec3.ZERO);
        var output = pilot(1, DRIVES).step(state, new AirshipPilot.Target(Vec3.ZERO, false, -179), GRAVITY);
        double yaw = 0;
        for (int i = 0; i < output.length; i++) {
            yaw += DRIVES.get(i).torque().y * output[i];
        }
        assertTrue(yaw < 0 && yaw > -.1);
    }
}
