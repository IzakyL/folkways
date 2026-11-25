package io.github.izakyl.folkways.core.solve.control;

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ControlSynthesisTest {

    private static final double TOLERANCE = 1e-6;

    @Test
    public void riccatiMatchesAnalyticDoubleIntegrator() {
        double[][] a = {{1, 1}, {0, 1}};
        double[][] b = {{0}, {1}};
        double[][] q = Linear.identity(2);
        double[][] r = {{1}};
        var synthesis = new Riccati.Synthesis(a, b, q, r);
        while (!synthesis.step()) {
            // Cold start: structured doubling.
        }
        assertNotNull("DARE cold start: " + synthesis.failure(), synthesis.result());
        // For Q=I, R=1, s=P01 obeys s^4-s^3-3s^2-s+1=0. Divide by s^2 and solve for s+1/s.
        double sum = (1 + Math.sqrt(21)) / 2;
        double cross = (sum + Math.sqrt(sum * sum - 4)) / 2;
        double velocity = cross * cross - 1;
        double position = cross * (cross + velocity) / (1 + velocity);
        double[][] expected = {{position, cross}, {cross, velocity}};
        var solution = synthesis.result();
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 2; column++) {
                assertEquals(expected[row][column], solution.p()[row][column], TOLERANCE);
            }
        }
        assertEquals(cross / (1 + velocity), solution.k()[0][0], TOLERANCE);
        assertEquals((cross + velocity) / (1 + velocity), solution.k()[0][1], TOLERANCE);

        var warm = new Riccati.Synthesis(a, b, q, r, solution.k());
        while (!warm.step()) {
            // The solved policy is a stabilizing Hewer initial condition.
        }
        assertNotNull("DARE warm start: " + warm.failure(), warm.result());
        assertEquals(position, warm.result().p()[0][0], TOLERANCE);
    }

    @Test
    public void quantizationCarryIsShapedNotIndependent() {
        // x_next = a*x + carry_previous - carry_next. Its shaped impulse has l1 mass 2 for 0<a<1,
        // whereas treating quantization as independent plant input would give 1/(1-a).
        double[][] a = {{0.5, 1}, {0, 0}};
        double[][] e = {{-1}, {1}};
        double[][] control = {{0.5, -1}};
        var shaped = ClosedLoop.certify(Linear.identity(2), control,
            List.of(new ClosedLoop.Variant(a, new double[2][1], new double[1][2])), e,
            new double[] {ClosedLoop.HALF_LEVEL}, new double[][] {{1, 0}});
        assertEquals(2 * ClosedLoop.HALF_LEVEL, shaped.sigma()[0], TOLERANCE);
        assertEquals("pre-round argument includes the carry once", 2 * ClosedLoop.HALF_LEVEL, shaped.delta()[0],
            TOLERANCE);
        assertEquals(shaped.delta()[0], shaped.reserve(0)[0], TOLERANCE);
    }

    @Test
    public void constantLoadSharesOneParameterWithItsEstimationError() {
        // a^k + (1-a)*sum_{j<k}a^j - 1 = 0 at every k.
        var constant = new ClosedLoop.Bounds(new double[][] {{1}}, new double[][] {{1}},
            List.of(new ClosedLoop.Variant(new double[][] {{0.5}}, new double[][] {{0}}, new double[][] {{0}})),
            new double[][] {{0.5}}, new double[] {1}, new double[0][1])
            .constant(0, 1, new double[][] {{1}}, new double[][] {{-1}});
        while (!constant.step()) {
            // A constant load and its initial estimation error must share one parameter, including the direct term.
        }
        assertEquals(0, constant.result().delta()[0], TOLERANCE);
    }

    @Test
    public void observerRecoversConstantDisturbanceInsideItsCertificate() {
        // Three integrating velocity states, each pushed by one constant load through one tick of 1/20.
        int states = 3;
        double tick = 0.05;
        double[][] plant = Linear.identity(states);
        double[][] input = new double[states][1];
        double[][] injection = new double[states][states];
        for (int axis = 0; axis < states; axis++) {
            injection[axis][axis] = tick;
        }
        double floor = Math.sqrt(Math.ulp(1.0));
        double[] process = {floor, floor, floor};
        double[] noise = {floor, floor, floor};
        double[] bounds = {1, 1, 1};
        var synthesis = new DisturbanceObserver.Synthesis(plant, input, injection, Linear.identity(states), process,
            bounds, noise);
        while (!synthesis.step()) {
            // Dual Riccati problem for the augmented constant-load model.
        }
        var observer = synthesis.result();
        assertNotNull("observer synthesis: " + synthesis.failure(), observer);

        double[][] closed = observer.errorDynamics();
        var lyapunov = new Riccati.Stein(closed, Linear.identity(closed.length));
        while (!lyapunov.step()) {
            // Frozen observer-error certificate.
        }
        assertNotNull("observer error dynamics contract", lyapunov.result());
        double[] errorBounds = new double[closed.length];
        System.arraycopy(process, 0, errorBounds, 0, states);
        System.arraycopy(bounds, 0, errorBounds, states, states);
        var certificate = ClosedLoop.certify(lyapunov.result(), new double[1][closed.length],
            List.of(new ClosedLoop.Variant(closed, new double[closed.length][1], new double[1][closed.length])),
            Linear.identity(closed.length), errorBounds, Linear.identity(closed.length));

        double[] injected = {0.1, -0.2, 0.3};
        double[] measured = new double[states];
        for (int step = 0; step < 20; step++) {
            observer.update(measured, new double[1]);
            for (int axis = 0; axis < states; axis++) {
                measured[axis] += tick * injected[axis];
            }
        }
        double[] estimate = observer.state();
        for (int axis = 0; axis < states; axis++) {
            assertTrue("velocity error inside peak-to-peak bound " + axis,
                Math.abs(measured[axis] - estimate[axis]) <= certificate.sigma()[axis]);
            assertTrue("load error inside peak-to-peak bound " + axis,
                Math.abs(injected[axis] - estimate[states + axis]) <= certificate.sigma()[states + axis]);
        }
        double[] recovered = observer.disturbance();
        for (int axis = 0; axis < states; axis++) {
            assertEquals(injected[axis], recovered[axis], 1e-3);
        }
    }

    @Test
    public void layoutNamesOneResponseSetPerDisturbance() {
        assertEquals(12, Layout.RIGID_BODY.states());
        assertEquals(6, Layout.RIGID_BODY.responses().length);
        assertThrows(IllegalArgumentException.class, () -> new Layout(2, 1, new int[] {0}, new int[0][]));
    }
}
