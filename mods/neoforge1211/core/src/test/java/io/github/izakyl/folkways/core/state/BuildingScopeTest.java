package io.github.izakyl.folkways.core.state;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Marks;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class BuildingScopeTest {

    private final BlockPos anchor = new BlockPos(0, 64, 0);
    private final Building building = new Building(UUID.randomUUID(), "folkways_core:test", new CompoundTag(),
            "Workshop", WorldPos.of(Level.OVERWORLD, anchor), Direction.NORTH,
            List.of(anchor, anchor.east(4)), Marks.EMPTY, 0);
    private final Scope scope = Scope.building(building, Set.of("facilities/ours"));

    private Scope.Affected cell(BlockPos pos) {
        return Scope.Affected.local(FacilityExtent.blocks(List.of(building.anchor().at(pos))));
    }

    private void refused(String path, Scope.Affected affected, boolean creation, String reason) {
        var failure = assertThrows(OperationRegistry.Refused.class, () -> scope.check(path, affected, creation));
        assertEquals("out_of_scope", failure.code);
        assertTrue(failure.getMessage().contains(path));
        assertTrue(failure.getMessage().contains(reason));
    }

    @Test
    public void blockCellsRespectOneCellMargin() {
        scope.check("blocks/minecraft:overworld/0,64,0", cell(anchor), false);
        scope.check("blocks/minecraft:overworld/1,65,1", cell(anchor.offset(1, 1, 1)), false);
        refused("blocks/minecraft:overworld/2,64,0", cell(anchor.east(2)), false, "outside");
        refused("blocks/minecraft:the_nether/0,64,0",
                Scope.Affected.local(FacilityExtent.blocks(List.of(WorldPos.of(Level.NETHER, anchor)))),
                false, "outside");
    }

    @Test
    public void globalPathsAreRefused() {
        refused("scripts/test.star", Scope.Affected.GLOBAL, false, "global");
    }

    @Test
    public void creationBoxesMustFitExpandedBounds() {
        var inside = Scope.Affected.local(new FacilityExtent(building.anchor().realm(),
                anchor.offset(-1, -1, -1), anchor.offset(5, 1, 1)));
        scope.check("facilities/new", inside, true);
        var outside = Scope.Affected.local(new FacilityExtent(building.anchor().realm(),
                anchor, anchor.east(6)));
        refused("facilities/new", outside, true, "outside");
    }

    @Test
    public void onlyOwnedFacilitiesMayBeEdited() {
        refused("facilities/theirs/parameters/speed", cell(anchor), false, "not owned");
        scope.check("facilities/ours/parameters/speed", cell(anchor), false);
        scope.check("buildings/" + building.id() + "/name", cell(anchor), false);
    }

    @Test
    public void registryChecksScopeBeforeReturningOperation() {
        var operations = new OperationRegistry();
        var spec = QueryRegistry.spec("edit", "Edit", new JsonObject());
        operations.registerInternal(new OperationRegistry.Spec(spec, "test", false), (context, args) -> null);
        var registry = new StateRegistry(operations);
        registry.register("facilities/*/parameters/*", keys -> { },
                (keys, value) -> new StateRegistry.Operation("edit", new JsonObject()), null,
                (context, keys, value) -> cell(anchor));
        var context = new StateContext(null, new Actor.Building(building.id()), scope);
        var value = new JsonPrimitive(1);
        assertEquals("edit", registry.operation(context, "facilities/ours/parameters/speed", value).name());
        assertThrows(OperationRegistry.Refused.class,
                () -> registry.operation(context, "facilities/theirs/parameters/speed", value));
    }
}
