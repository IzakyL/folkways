package io.github.izakyl.folkways.core.shell.create.control;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.net.CardOrders;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot;
import io.github.izakyl.folkways.core.solve.control.CraftModel;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.Arrays;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

public final class HelmFixture {
    private HelmFixture() {
    }

    public static void checkOrders(GameTestHelper helper, Colony colony, Typewriter helm) {
        var level = helper.getLevel();
        var service = DefinedFacilities.of(colony).orElseThrow();
        var runtime = service.runtime(helm.id());
        helper.assertTrue(runtime.isPresent(), "completed ship has a control card");
        var facility = runtime.orElseThrow().facility();
        helper.assertTrue(runtime.orElseThrow().selection().isPresent(), "the entire hull can be selected");
        helper.assertTrue(facility.card().control().stream().anyMatch(element ->
            element instanceof Card.Element.Target target && target.defaultCommand() && target.pick() == Card.Pick.GROUND
                && !target.throughLiquids()), "right click gives a destination, on water too");
        helper.assertTrue(service.crew(helm.id()).orElseThrow().posts(level) == 1, "one resident post");
        var drive = (Signal) facility.resolve(level).get("fly");
        Value goal = Value.of(10, 80, 10);
        helper.assertTrue(!drive.direct() && drive.write(level, null, goal) == Signal.Write.REFUSED,
            "the player cannot drive the helm remotely");
        var body = PersonBody.RESIDENT.get().create(level);
        var feet = helm.seat().offset(helm.seat().subtract(helm.getBlockPos()));
        body.setPos(WorldSpaces.world(level, WorldSpaces.at(level, feet)).orElseThrow().add(0, .02, 0));
        body.setOnGround(true);
        helper.assertTrue(level.addFreshEntity(body), "resident aboard");
        colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
        body.joinColony(colony.id());
        colony.entered(body);
        var labor = new LaborFixture(colony, level);
        Cleanup.on(helper, () -> {
            labor.close();
            body.discard();
        });
        helper.onEachTick(labor::tick);
        helper.assertTrue(drive.write(level, body, goal) == Signal.Write.REFUSED, "resident must be seated");
        helper.assertTrue(service.crew(helm.id()).orElseThrow().board(level).isEmpty(), "call the helm crew");
        var operating = Operations.find(colony, helm.id()).orElseThrow();
        var problems = CardOrders.apply(FakePlayerFactory.getMinecraft(level), operating,
            new CardOrders.Press.Pick(0, "fly", goal));
        helper.assertTrue(problems.isEmpty(), "dispatch to the helm post: " + problems);
        helper.assertTrue(((Terminal) level.getBlockEntity(helm.points().getFirst())).signal() == 0,
            "an unstaffed helm produces no signal");
    }

    public static void checkStaffed(GameTestHelper helper, Colony colony, Typewriter helm) {
        var level = helper.getLevel();
        var service = DefinedFacilities.of(colony).orElseThrow();
        helper.assertTrue(service.crew(helm.id()).orElseThrow().staffed(level) == 1, "resident takes the helm");
        var operating = Operations.find(colony, helm.id()).orElseThrow();
        var result = service.recent(service.facility(helm.id()).orElseThrow().name());
        helper.assertTrue(result.filter(r -> r.routine().equals("fly") && r.ending().equals("stalled")).isPresent(),
            "the resident rejects flight without directional thrust: " + result);
        var index = operating.card().elements().size() - 1;
        var refusal = CardOrders.apply(FakePlayerFactory.getMinecraft(level), operating,
            new CardOrders.Press.Run(index, "stop"));
        helper.assertTrue(refusal.isEmpty(), "end flight through the control card: " + refusal);
    }

    public static void checkRelease(GameTestHelper helper, Colony colony, Typewriter helm) {
        var level = helper.getLevel();
        var service = DefinedFacilities.of(colony).orElseThrow();
        var result = service.recent(service.facility(helm.id()).orElseThrow().name());
        helper.assertTrue(result.filter(r -> r.routine().equals("stop") && r.ending().equals("done")).isPresent(),
            "the seated resident executes the card button: " + result);
        var operator = service.posts().occupant(level, HubPosts.post(level, helm).orElseThrow()).orElseThrow();
        var terminal = (Terminal) level.getBlockEntity(helm.points().getFirst());
        helper.assertTrue(terminal.staffedBy(operator.body()), "pilot holds the typewriter seat");
        var flight = HelmFlight.survey(level, helm);
        helper.assertTrue(flight != null && flight.take(level, operator), "pilot leases the linked burner");
        try {
            var burner = (HotAirBurnerBlockEntity) level.getBlockEntity(terminal.getBlockPos()
                .relative(terminal.getBlockState().getValue(TerminalBlock.FACING).getOpposite()));
            burner.removeFromBalloon();
            var state = flight.state();
            flight.aim(new AirshipPilot.Target(state.position(), false, flight.pilot.heading(state)));
            helper.assertTrue(flight.tick() && burner.getBalloon() instanceof ServerBalloon,
                "an idle burner rediscovers its gas cell without ending flight");
            terminal.output(operator.body(), 9);
            helper.assertTrue(terminal.signal() == 9, "seated resident controls the terminal");
            operator.body().stopRiding();
            helper.assertTrue(!flight.tick() && terminal.signal() == 0, "leaving the seat stops control immediately");
        } finally {
            flight.release();
        }
    }

    public static void checkHoverAllocation(GameTestHelper helper, Typewriter helm) {
        var level = helper.getLevel();
        var flight = HelmFlight.survey(level, helm);
        helper.assertTrue(flight != null, "the helm surveys the four gas cells and two propellers");
        var pose = flight.ship.logicalPose();
        var links = Linkage.analyze(level, helm.points()).accepted();
        double[] lift = new double[links.size()];
        double gravity = DimensionPhysicsData.getGravity(level, pose.position()).length();
        for (int i = 0; i < links.size(); i++) {
            if (level.getBlockEntity(links.get(i).effector().block(level)) instanceof HotAirBurnerBlockEntity burner) {
                var cell = (ServerBalloon) burner.getBalloon();
                var centre = pose.transformPosition(CraftModel.joml(cell.getCenter()));
                double pressure = DimensionPhysicsData.getAirPressure(level, centre);
                double volume = Math.min(cell.getCapacity(), burner.getBehaviour(ScrollValueBehaviour.TYPE).getValue());
                lift[i] = volume * burner.getLiftingGasType().getLiftStrength() * gravity * pressure;
            }
        }

        // Command only a fraction of the available lift so even a heavy hull can trim without saturating.
        // The surveyed actuators keep their real force at this altitude. Only the requested load is scaled.
        double load = Arrays.stream(lift).sum() * .25;
        helper.assertTrue(load > 0, "the burners can provide lift");
        var state = CraftModel.State.rest(Vec3.ZERO);
        var hold = new AirshipPilot.Target(Vec3.ZERO, false, flight.pilot.heading(state));
        var demand = new Vec3(0, -load / flight.ship.getMassTracker().getMass(), 0);
        var output = flight.pilot.step(state, hold, demand);
        double support = 0;
        for (int i = 0; i < lift.length; i++) {
            support += output[i] * lift[i];
        }
        helper.assertTrue(Math.abs(support - load) < load * 1e-5,
            "hover at ambient pressure needs " + load + " but the allocated cells supply " + support);
    }

    public static void checkSingleDrive(GameTestHelper helper, Typewriter helm) {
        var flight = HelmFlight.survey(helper.getLevel(), helm);
        helper.assertTrue(flight != null, "the helm identifies its propulsion module");
        helper.assertTrue(!flight.ready(), "a single propulsion module cannot trim and steer the ship");
    }
}
