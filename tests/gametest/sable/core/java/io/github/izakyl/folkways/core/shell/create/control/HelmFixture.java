package io.github.izakyl.folkways.core.shell.create.control;

import net.minecraft.gametest.framework.GameTestHelper;

public final class HelmFixture {
    private HelmFixture() {
    }

    public static void checkSingleDrive(GameTestHelper helper, Typewriter helm) {
        var flight = HelmFlight.survey(helper.getLevel(), helm);
        helper.assertTrue(flight != null, "the helm identifies its propulsion module");
        helper.assertTrue(!flight.ready(), "a single propulsion module cannot trim and steer the ship");
    }
}
