package io.github.izakyl.folkways.vanilla.facility;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class FacilityOperationGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FacilityOperationGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void explicitSiteIsIndependentOfExtentAndDefaultFallsBack(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var context = new StateContext(colony, new Actor.Building(UUID.randomUUID()), Scope.COLONY);
        BlockPos first = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos last = first.east(2);
        try {
            JsonObject zone = new JsonObject();
            zone.addProperty("kind", "folkways_vanilla:farm");
            zone.addProperty("dimension", level.dimension().location().toString());
            zone.add("from", position(first));
            zone.add("to", position(last));
            zone.add("site", position(last));
            UUID area = create(context, "area", zone);
            var held = HeldFacilities.find(colony, area).orElseThrow();
            helper.assertValueEqual(held.site(), WorldPos.of(level, last), "explicit area site");
            helper.assertTrue(held.covers(level, WorldPos.of(level, first)), "extent still covers the first cell");

            JsonObject route = new JsonObject();
            route.addProperty("kind", "folkways_vanilla:patrol");
            route.addProperty("dimension", level.dimension().location().toString());
            JsonArray points = new JsonArray();
            points.add(position(first));
            points.add(position(last));
            route.add("points", points);
            UUID fallback = create(context, "fallback", route);
            helper.assertValueEqual(HeldFacilities.find(colony, fallback).orElseThrow().site(),
                WorldPos.of(level, first), "a script without a site retains the first point");
            route.add("site", position(last));
            UUID explicit = create(context, "explicit", route);
            helper.assertValueEqual(HeldFacilities.find(colony, explicit).orElseThrow().site(),
                WorldPos.of(level, last), "explicit path site");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    private static UUID create(StateContext context, String name, JsonObject drawing) {
        var registry = StateRegistry.STATES;
        var operation = registry.operation(context, "facilities/" + name, drawing);
        var result = registry.operations().prepare(context, operation.name(), operation.arguments()).apply().get().join();
        return UUID.fromString(result.data().get("holding_id").getAsString());
    }

    private static JsonObject position(BlockPos cell) {
        JsonObject result = new JsonObject();
        result.addProperty("x", cell.getX());
        result.addProperty("y", cell.getY());
        result.addProperty("z", cell.getZ());
        return result;
    }
}
