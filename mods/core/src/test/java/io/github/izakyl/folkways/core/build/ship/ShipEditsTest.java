package io.github.izakyl.folkways.core.build.ship;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.Pattern;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class ShipEditsTest {

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void netsStayLockedUnlessTheirEndsMoveApart() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        var cell = new ShipAssembly.RouteCell(new BlockPos(5, 0, 0), Blocks.STONE.defaultBlockState());
        var still = new ShipAssembly.Net(UUID.randomUUID(), "walk",
            List.of(new ShipAssembly.End(a, "back"), new ShipAssembly.End(c, "back")), List.of(cell));
        var together = new ShipAssembly.Net(UUID.randomUUID(), "walk",
            List.of(new ShipAssembly.End(b, "back"), new ShipAssembly.End(c, "front")), List.of(cell));
        var apart = new ShipAssembly.Net(UUID.randomUUID(), "walk",
            List.of(new ShipAssembly.End(a, "back"), new ShipAssembly.End(c, "front")), List.of(cell));
        RoomPort here = new RoomPort("p", "walk", Direction.NORTH, BlockPos.ZERO);
        RoomPort there = new RoomPort("p", "walk", Direction.NORTH, new BlockPos(0, 0, -2));
        var settled = ShipEdits.settle(List.of(still, together, apart), end -> here,
            end -> end.room().equals(a) ? here : there);
        // still: a stays, c moves -> rerouted; together: both move -> carried; apart: rerouted.
        assertTrue(settled.get(0).cells().isEmpty());
        assertEquals(new BlockPos(5, 0, -2), settled.get(1).cells().getFirst().at());
        assertTrue(settled.get(2).cells().isEmpty());
        var unmoved = ShipEdits.settle(List.of(still), end -> here, end -> here);
        assertEquals(still, unmoved.getFirst());
    }

    @Test
    public void portsThatMeetWhenARoomIsAddedAreJoinedToo() {
        ResourceLocation id = ResourceLocation.parse("folkways_core:test_bay");
        Pattern bay = Pattern.inline(id, """
            knobs = []
            def ports(site):
                return [port("back", "walk", "south", point(0, 0, 0)),
                        port("left", "shaft", "south", point(1, 0, 0)),
                        port("right", "shaft", "south", point(-1, 0, 0))]
            def draw(site):
                return [blocks("bay", {point(x, y, -z): "minecraft:stone" for x in range(-2, 3)
                    for y in range(0, 3) for z in range(4)})]
            """);
        var bays = new ShipAssemblies(ignored -> bay);
        var a = new ShipAssembly.Room(UUID.randomUUID(), id, new net.minecraft.nbt.CompoundTag(), BlockPos.ZERO,
            Rotation.NONE);
        var assembly = new ShipAssembly(List.of(a), List.of());
        var b = new ShipAssembly.Room(UUID.randomUUID(), id, new net.minecraft.nbt.CompoundTag(), BlockPos.ZERO,
            Rotation.NONE);
        var snap = bays.snap(assembly, new ShipAssembly.End(a.id(), "back"), b, "back").stream()
            .filter(ShipAssemblies.Snap::fits).findFirst().orElseThrow();
        assertEquals(1, ShipEdits.add(assembly, snap).joins().size());
        var joined = ShipEdits.add(bays, assembly, snap);
        assertEquals(3, joined.joins().size());
        var check = bays.check(joined, null, mod -> true);
        assertTrue(check.problems().toString(), check.problems().isEmpty());
        assertTrue(check.hints().isEmpty());
    }
}
