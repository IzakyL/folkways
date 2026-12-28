package io.github.izakyl.folkways.core.state;

import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.internal.ActionTools;
import io.github.izakyl.folkways.core.state.internal.StateTools;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class StateFootprintTest {

    private final StateContext context = new StateContext(null, new Actor.Building(UUID.randomUUID()), Scope.COLONY);

    private static StateRegistry registry() {
        var actions = new OperationRegistry();
        ActionTools.register(actions);
        var states = new StateRegistry(actions);
        StateTools.register(states);
        return states;
    }

    @Test
    public void everyWritablePatternDeclaresItsFootprint() {
        assertEquals(Set.of(
                "blocks/*/*", "blocks/*/*/links", "buildings/*", "buildings/*/actions/*", "buildings/*/name", "builds/*",
                "colony/engage", "colony/equipment", "colony/facilities", "colony/hours",
                "colony/work/*", "districts/*/paint/*", "facilities/*", "facilities/*/definition",
                "facilities/*/label", "facilities/*/operators", "facilities/*/parameters/*",
                "facilities/*/routines/*", "facilities/*/runs/*", "facilities/*/triggers/*",
                "facilities/*/triggers/*/backoff", "facilities/*/triggers/*/enabled",
                "facilities/*/triggers/*/retries", "facility_groups/*", "facility_groups/*/operators",
                "fields/*", "nodes/*", "resident_groups/*", "resident_groups/*/engage",
                "resident_groups/*/equipment", "resident_groups/*/facilities", "resident_groups/*/hours",
                "resident_groups/*/work/*", "residents/*/engage", "residents/*/equipment",
                "residents/*/facilities", "residents/*/hours", "residents/*/name", "residents/*/work/*",
                "scripts/*", "surveys/*"),
                registry().writablePatterns());
        assertThrows(IllegalArgumentException.class, () -> new StateRegistry(new OperationRegistry())
                .register("test", keys -> { }, (keys, value) -> null, null, null));
    }

    @Test
    public void blockPathsParseCoordinatesAndDimension() {
        var states = registry();
        var affected = states.affected(context, "blocks/minecraft:the_nether/-12,64,-3", JsonNull.INSTANCE);
        assertEquals(Set.of(WorldPos.of(Level.NETHER, new BlockPos(-12, 64, -3))),
                Set.copyOf(affected.extent().cells()));
        for (String path : Set.of("blocks/minecraft:overworld/1,2", "blocks/minecraft:overworld/1,a,3",
                "blocks/INVALID/1,2,3", "blocks/minecraft:overworld/1,2,3,4",
                "blocks/minecraft:overworld/2147483648,2,3")) {
            assertThrows(IllegalArgumentException.class, () -> states.checkRead(path));
        }
    }

    @Test
    public void globalPathsDoNotClaimBuildingCells() {
        var states = registry();
        assertEquals(Scope.Affected.GLOBAL, states.affected(context, "scripts/test.star", JsonNull.INSTANCE));
        assertEquals(Scope.Affected.GLOBAL, states.affected(context,
                "districts/" + UUID.randomUUID() + "/paint/new", JsonNull.INSTANCE));
        assertEquals(Scope.Affected.GLOBAL, states.affected(context, "residents/"
                + UUID.randomUUID() + "/name", JsonNull.INSTANCE));
        assertEquals(Scope.Affected.GLOBAL,
                states.affected(context, "colony/work/folkways_core:test", JsonNull.INSTANCE));
    }

    @Test
    public void requestedBoxesAndCorridorsHaveSpatialFootprints() {
        var states = registry();
        var area = JsonParser.parseString("""
                {"dimension":"minecraft:overworld","from":{"x":1,"y":2,"z":3},"to":{"x":3,"y":4,"z":5}}
                """);
        var affected = states.affected(context, "facilities/new", area);
        assertFalse(affected.global());
        assertTrue(affected.extent().contains(WorldPos.of(Level.OVERWORLD, new BlockPos(2, 3, 4))));
        assertFalse(affected.extent().contains(WorldPos.of(Level.OVERWORLD, new BlockPos(4, 3, 4))));
        var line = JsonParser.parseString("""
                {"dimension":"minecraft:overworld","points":[{"x":1,"y":2,"z":3},{"x":3,"y":2,"z":3}]}
                """);
        for (String path : Set.of("builds/new", "surveys/new")) {
            var corridor = states.affected(context, path, line);
            assertFalse(corridor.global());
            assertTrue(corridor.extent().contains(WorldPos.of(Level.OVERWORLD, new BlockPos(2, 2, 3))));
        }
    }
}
