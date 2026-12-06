package io.github.izakyl.folkways.core.build.ship;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.Chosen;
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

    private static final ResourceLocation ID = ResourceLocation.parse("folkways_core:test_hall");
    private static Pattern pattern;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        pattern = Pattern.inline(ID, """
            knobs = [count("length", 2, 8, default = 3), flag("side", default = False)]
            def ports(site):
                found = [port("back", "walk", "both", "south", point(0, 0, 0)),
                         port("front", "walk", "both", "north", point(0, 0, -site.count("length")))]
                if site.flag("side"):
                    found.append(port("side", "walk", "both", "east", point(1, 0, -1)))
                return found
            def draw(site):
                return [blocks("hall", {point(x, y, -z): "minecraft:stone" for x in range(-1, 2)
                    for y in range(0, 3) for z in range(site.count("length") + 1)})]
            """);
    }

    private final ShipAssemblies assemblies = new ShipAssemblies(id -> pattern);

    private static ShipAssembly.Room room(int length, boolean side) {
        var knobs = Chosen.defaults(pattern.knobs()).save();
        knobs.putInt("length", length);
        knobs.putBoolean("side", side);
        return new ShipAssembly.Room(UUID.randomUUID(), ID, knobs, BlockPos.ZERO, Rotation.NONE);
    }

    private ShipAssembly attach(ShipAssembly assembly, ShipAssembly.Room to, String port, ShipAssembly.Room room) {
        var snap = assemblies.snap(assembly, new ShipAssembly.End(to.id(), port), room, "back").stream()
            .filter(ShipAssemblies.Snap::fits).findFirst().orElseThrow();
        return ShipEdits.add(assembly, snap);
    }

    private static ShipAssembly.Room find(ShipAssembly assembly, UUID id) {
        return assembly.rooms().stream().filter(room -> room.id().equals(id)).findFirst().orElseThrow();
    }

    private static net.minecraft.nbt.CompoundTag knobs(ShipAssembly.Room room, int length, boolean side) {
        var knobs = room.knobs();
        knobs.putInt("length", length);
        knobs.putBoolean("side", side);
        return knobs;
    }

    @Test
    public void aLongerRoomCarriesTheRoomsBeyondItsMovedPort() {
        var a = room(3, false);
        var b = room(3, false);
        var c = room(3, false);
        var assembly = attach(new ShipAssembly(List.of(a), List.of()), a, "front", b);
        assembly = attach(assembly, find(assembly, b.id()), "front", c);
        BlockPos bAt = find(assembly, b.id()).origin();
        BlockPos cAt = find(assembly, c.id()).origin();
        var outcome = ShipEdits.retune(assemblies, assembly, a.id(), knobs(a, 5, false));
        var done = (ShipEdits.Done) outcome;
        assertEquals(bAt.north(2), find(done.assembly(), b.id()).origin());
        assertEquals(cAt.north(2), find(done.assembly(), c.id()).origin());
        assertEquals(BlockPos.ZERO, find(done.assembly(), a.id()).origin());
        assertTrue(assemblies.check(done.assembly(), null, mod -> true).problems().isEmpty());
        // Rooms behind the unmoved back port stay where they are.
        var d = room(3, false);
        var behind = attach(done.assembly(), a, "back", d);
        BlockPos dAt = find(behind, d.id()).origin();
        var shorter = (ShipEdits.Done) ShipEdits.retune(assemblies, behind, a.id(), knobs(a, 2, false));
        assertEquals(dAt, find(shorter.assembly(), d.id()).origin());
        assertEquals(cAt.south(1), find(shorter.assembly(), c.id()).origin());
    }

    @Test
    public void aResizeThatBringsRoomsTogetherIsRefusedWhereTheyMeet() {
        var a = room(3, false);
        var b = room(3, false);
        var assembly = attach(new ShipAssembly(List.of(a), List.of()), a, "front", b);
        var blocker = room(3, false);
        blocker = new ShipAssembly.Room(blocker.id(), ID, blocker.knobs(), new BlockPos(0, 0, -9), Rotation.NONE);
        List<ShipAssembly.Room> rooms = new java.util.ArrayList<>(assembly.rooms());
        rooms.add(blocker);
        assembly = new ShipAssembly(rooms, assembly.joins());
        assertTrue(assemblies.check(assembly, null, mod -> true).problems().isEmpty());
        var outcome = ShipEdits.retune(assemblies, assembly, a.id(), knobs(a, 6, false));
        assertTrue(outcome.toString(), outcome instanceof ShipEdits.Refused refused
            && refused.reason().equals("overlap") && refused.where().getFirst().minZ() == -9);
        assertTrue(ShipEdits.retune(assemblies, assembly, a.id(), knobs(a, 5, false)) instanceof ShipEdits.Done);
    }

    @Test
    public void aJoinedPortCannotBeTakenAway() {
        var a = room(4, true);
        var assembly = attach(new ShipAssembly(List.of(a), List.of()), a, "side", room(3, false));
        var outcome = ShipEdits.retune(assemblies, assembly, a.id(), knobs(a, 4, false));
        assertTrue(outcome instanceof ShipEdits.Refused refused && refused.reason().equals("port_gone"));
        // A free one can.
        var lone = new ShipAssembly(List.of(a), List.of());
        assertTrue(ShipEdits.retune(assemblies, lone, a.id(), knobs(a, 4, false)) instanceof ShipEdits.Done);
    }

    @Test
    public void netsStayLockedUnlessTheirEndsMoveApart() {
        var a = room(3, false);
        var b = room(3, false);
        var c = room(3, false);
        var assembly = attach(new ShipAssembly(List.of(a), List.of()), a, "front", b);
        assembly = attach(assembly, find(assembly, b.id()), "front", c);
        var cell = new ShipAssembly.RouteCell(new BlockPos(5, 0, 0), Blocks.STONE.defaultBlockState());
        var still = new ShipAssembly.Net(UUID.randomUUID(), "walk",
            List.of(new ShipAssembly.End(a.id(), "back"), new ShipAssembly.End(c.id(), "back")), List.of(cell));
        var together = new ShipAssembly.Net(UUID.randomUUID(), "walk",
            List.of(new ShipAssembly.End(b.id(), "back"), new ShipAssembly.End(c.id(), "front")), List.of(cell));
        var apart = new ShipAssembly.Net(UUID.randomUUID(), "walk",
            List.of(new ShipAssembly.End(a.id(), "back"), new ShipAssembly.End(c.id(), "front")), List.of(cell));
        RoomPort here = new RoomPort("p", "walk", "both", Direction.NORTH, BlockPos.ZERO);
        RoomPort there = new RoomPort("p", "walk", "both", Direction.NORTH, new BlockPos(0, 0, -2));
        var settled = ShipEdits.settle(List.of(still, together, apart), end -> here,
            end -> end.room().equals(a.id()) ? here : end.room().equals(b.id()) || end.room().equals(c.id())
                ? there : here);
        // still: a stays, c moves -> rerouted; together: both move -> carried; apart: rerouted.
        assertTrue(settled.get(0).cells().isEmpty());
        assertEquals(new BlockPos(5, 0, -2), settled.get(1).cells().getFirst().at());
        assertTrue(settled.get(2).cells().isEmpty());
        var unmoved = ShipEdits.settle(List.of(still), end -> here, end -> here);
        assertEquals(still, unmoved.getFirst());
        var rerouted = new ShipAssembly(assembly.rooms(), assembly.joins(), settled);
        assertEquals(List.of(settled.get(0), settled.get(2)), ShipEdits.unrouted(rerouted));
    }

    @Test
    public void removingARoomTakesItsJoinsAndLeavesNetsUnrouted() {
        var a = room(3, false);
        var b = room(3, false);
        var c = room(3, true);
        var assembly = attach(new ShipAssembly(List.of(a), List.of()), a, "front", b);
        assembly = attach(assembly, a, "back", c);
        var cell = new ShipAssembly.RouteCell(new BlockPos(9, 0, 0), Blocks.STONE.defaultBlockState());
        var net = new ShipAssembly.Net(UUID.randomUUID(), "walk", List.of(new ShipAssembly.End(b.id(), "front"),
            new ShipAssembly.End(c.id(), "side"), new ShipAssembly.End(a.id(), "back")), List.of(cell));
        var lonely = new ShipAssembly.Net(UUID.randomUUID(), "walk", List.of(new ShipAssembly.End(b.id(), "back"),
            new ShipAssembly.End(a.id(), "front")), List.of(cell));
        assembly = new ShipAssembly(assembly.rooms(), assembly.joins(), List.of(net, lonely));
        var removed = ShipEdits.remove(assembly, b.id());
        assertEquals(2, removed.rooms().size());
        assertEquals(1, removed.joins().size());
        assertEquals(1, removed.nets().size());
        assertEquals(2, removed.nets().getFirst().ends().size());
        assertTrue(removed.nets().getFirst().cells().isEmpty());
    }

    @Test
    public void aHangingRoomCanBeTurnedAmongTheWaysItFits() {
        var a = room(3, false);
        var b = room(3, false);
        var assembly = attach(new ShipAssembly(List.of(a), List.of()), a, "front", b);
        var ways = ShipEdits.turns(assemblies, assembly, b.id());
        assertEquals(2, ways.size());
        for (var way : ways) {
            var placed = ShipEdits.place(assembly, way);
            assertTrue(assemblies.check(placed, null, mod -> true).problems().isEmpty());
            assertEquals(2, placed.rooms().size());
        }
        assertFalse(ways.get(0).join().equals(ways.get(1).join()));
        var c = room(3, false);
        var middle = attach(assembly, find(assembly, b.id()), "front", c);
        assertTrue(ShipEdits.turns(assemblies, middle, b.id()).isEmpty());
    }

    @Test
    public void portsThatMeetWhenARoomIsAddedAreJoinedToo() {
        ResourceLocation id = ResourceLocation.parse("folkways_core:test_bay");
        Pattern bay = Pattern.inline(id, """
            knobs = []
            def ports(site):
                return [port("back", "walk", "both", "south", point(0, 0, 0)),
                        port("left", "shaft", "offers", "south", point(1, 0, 0)),
                        port("right", "shaft", "needs", "south", point(-1, 0, 0))]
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
        assertTrue(check.unmet().isEmpty());
    }
}
