package io.github.izakyl.folkways.core.shell.create.control;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.net.CardOrders;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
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
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

public final class HelmFixture {
    private HelmFixture() {
    }

    private static String resource(String name) {
        try (var input = HelmFixture.class.getResourceAsStream("/sortie/helm." + name)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public static void checkOrders(GameTestHelper helper, Colony colony, Typewriter helm) {
        var level = helper.getLevel();
        var service = DefinedFacilities.of(colony).orElseThrow();
        var template = JsonParser.parseString(resource("json")).getAsJsonObject();
        var definition = new Gson().fromJson(template, new TypeToken<Map<String, Object>>() {});
        var at = WorldSpaces.at(level, helm.getBlockPos());
        var extent = FacilityExtent.blocks(List.of(at, WorldSpaces.at(level, helm.seat())));
        definition.put("extent", DefinitionCodec.extent(extent));
        definition.put("anchor", List.of(at.cell().getX(), at.cell().getY(), at.cell().getZ()));
        var routines = new LinkedHashMap<String, Object>();
        var triggers = new LinkedHashMap<String, Object>();
        String source = resource("star");
        for (var row : template.getAsJsonObject("ui").getAsJsonObject("card").getAsJsonArray("control")) {
            var element = row.getAsJsonObject();
            var name = element.get(element.has("target") ? "target" : "button").getAsString();
            routines.put(name, Map.of("source", source, "with", Map.of("order", name)));
            triggers.put(name, Map.of("kind", "manual", "routine", name));
        }
        definition.put("routines", routines);
        definition.put("triggers", triggers);
        var problems = service.apply(service.preview("Sortie", Optional.of(definition)));
        helper.assertTrue(problems.isEmpty(), "install sortie facility: " + problems);
        var facility = service.facilities().getFirst();
        helper.assertTrue(facility.card().control().stream().anyMatch(element ->
            element instanceof Card.Element.Target target && target.defaultCommand() && target.pick() == Card.Pick.GROUND
                && !target.throughLiquids()), "right click gives a destination, on water too");
        helper.assertTrue(service.crew(facility.id()).orElseThrow().posts(level) == 1, "one resident post");
        var drive = (Signal) facility.resolve(level).get("servo");
        Value goal = Value.of(10, 80, 10);
        Value release = DefinitionCodec.object(Map.of());
        helper.assertTrue(!drive.direct() && drive.write(level, null, release) == Signal.Write.REFUSED,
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
        helper.assertTrue(drive.write(level, body, release) == Signal.Write.REFUSED, "resident must be seated");
        helper.assertTrue(service.crew(facility.id()).orElseThrow().board(level).isEmpty(), "call the helm crew");
        var operating = Operations.find(colony, facility.id()).orElseThrow();
        var refusal = CardOrders.apply(FakePlayerFactory.getMinecraft(level), operating,
            new CardOrders.Press.Pick(0, "fly", goal));
        helper.assertTrue(refusal.isEmpty(), "dispatch to the helm post: " + refusal);
        helper.assertTrue(((Terminal) level.getBlockEntity(helm.points().getFirst())).signal() == 0,
            "an unstaffed helm produces no signal");
    }

    public static void checkStaffed(GameTestHelper helper, Colony colony, Typewriter helm) {
        var level = helper.getLevel();
        var service = DefinedFacilities.of(colony).orElseThrow();
        var facility = service.facilities().getFirst();
        helper.assertTrue(service.crew(facility.id()).orElseThrow().staffed(level) == 1, "resident takes the helm");
        var operating = Operations.find(colony, facility.id()).orElseThrow();
        var result = service.recent("Sortie");
        helper.assertTrue(result.filter(r -> r.routine().equals("fly") && r.ending().equals("stalled")
                && r.reason().orElse("").equals("folkways.refusal.facility.refused")).isPresent(),
            "the resident rejects flight without directional thrust: " + result);
        var index = operating.card().elements().size() - 1;
        var refusal = CardOrders.apply(FakePlayerFactory.getMinecraft(level), operating,
            new CardOrders.Press.Run(index, "stop"));
        helper.assertTrue(refusal.isEmpty(), "end flight through the control card: " + refusal);
    }

    public static void checkRelease(GameTestHelper helper, Colony colony, Typewriter helm) {
        var level = helper.getLevel();
        var service = DefinedFacilities.of(colony).orElseThrow();
        var result = service.recent("Sortie");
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
        helper.assertTrue(flight != null, "the helm surveys its gas cells and propellers");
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
