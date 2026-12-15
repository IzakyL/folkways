package io.github.izakyl.folkways.core.build.ship;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.base.persist.Reader;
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

public class ShipAssemblyTest {

    private static final ResourceLocation ID = ResourceLocation.parse("folkways_core:test_room");
    private static Pattern pattern;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        pattern = Pattern.inline(ID, """
            knobs = [count("length", 2, 8, default = 3), flag("demand", default = False),
                     flag("brick", default = False)]
            def ports(site):
                return [port("back", "walk", "south", point(0, 0, 0)),
                        port("front", "walk", "north", point(0, 0, -site.count("length")))]
            def draw(site):
                material = "minecraft:bricks" if site.flag("brick") else "minecraft:stone"
                laid = {point(x, y, -z): material for x in range(-1, 2)
                    for y in range(0, 3) for z in range(site.count("length") + 1)}
                laid[point(0, 0, 0)] = "minecraft:air"
                laid[point(0, 1, 0)] = "minecraft:air"
                return [blocks("room", laid)]
            """);
    }

    private final ShipAssemblies assemblies = new ShipAssemblies(id -> pattern);

    private static ShipAssembly.Room room(BlockPos origin, Rotation rotation, int length) {
        var knobs = Chosen.defaults(pattern.knobs()).save();
        knobs.putInt("length", length);
        return new ShipAssembly.Room(UUID.randomUUID(), ID, knobs, origin, rotation);
    }

    @Test
    public void snapsAndChecksSharedWall() {
        var first = room(BlockPos.ZERO, Rotation.NONE, 3);
        var second = room(BlockPos.ZERO, Rotation.NONE, 4);
        var initial = new ShipAssembly(List.of(first), List.of());
        var free = new ShipAssembly.End(first.id(), "back");
        var snap = assemblies.snap(initial, free, second, "back").getFirst();
        assertTrue(snap.problems().toString(), snap.fits());
        assertEquals(Rotation.CLOCKWISE_180, snap.room().rotation());
        assertEquals(BlockPos.ZERO, snap.room().origin());
        var joined = new ShipAssembly(List.of(first, snap.room()), List.of(snap.join()));
        assertEquals(joined, ShipAssembly.load(joined.save()));
        assertTrue(assemblies.check(joined, null, mod -> true).hints().isEmpty());
        assertEquals(2, assemblies.check(joined, null, mod -> true).free().size());
        var compiled = assemblies.compile(joined, "ship", 0);
        var drawing = compiled.blueprint().assembly().orElseThrow();
        assertEquals(joined, drawing.assembly());
        assertEquals(drawing, AssemblyDrawing.load(Reader.of(drawing.save())));
        assertTrue(compiled.blueprint().blocks().stream().anyMatch(block ->
            block.offset().offset(compiled.corner()).equals(BlockPos.ZERO) && block.state().isAir()));
        assertFalse(assemblies.check(new ShipAssembly(List.of(first, second), List.of()), null, mod -> true)
            .problems().isEmpty());
        var style = new ShipStyle(ID, Map.of(ID, List.of("create")), List.of());
        assertTrue(assemblies.candidates(initial, free, style, mod -> false).isEmpty());
        assertFalse(assemblies.candidates(initial, free, style, mod -> true).isEmpty());
        assertFalse(assemblies.check(joined, style, mod -> false).problems().isEmpty());
    }

    @Test
    public void diffUsesAssemblyCoordinatesNotTheBoundingBox() {
        var first = room(BlockPos.ZERO, Rotation.NONE, 3);
        var longer = new ShipAssembly.Room(first.id(), ID, room(BlockPos.ZERO, Rotation.NONE, 5).knobs(),
            first.origin(), first.rotation());
        var old = assemblies.compile(new ShipAssembly(List.of(first), List.of()), "old", 0);
        var changed = assemblies.compile(new ShipAssembly(List.of(longer), List.of()), "new", 0);
        var diff = assemblies.diff(old, changed);
        assertEquals(Blocks.STONE.defaultBlockState(), diff.get(new BlockPos(0, 0, -5)).state());
        assertFalse(diff.containsKey(BlockPos.ZERO));
        assertTrue(assemblies.diff(changed, old).get(new BlockPos(0, 0, -5)).state().isAir());
        var knobs = first.knobs();
        knobs.putBoolean("brick", true);
        var brick = new ShipAssembly.Room(first.id(), ID, knobs, first.origin(), first.rotation());
        var replaced = assemblies.compile(new ShipAssembly(List.of(brick), List.of()), "brick", 0);
        assertEquals(Blocks.BRICKS.defaultBlockState(), assemblies.diff(old, replaced)
            .get(new BlockPos(0, 0, -3)).state());
    }

    @Test
    public void aRotatedPortSnapsOnAnOffsetWallButCannotEnterAnotherRoom() {
        var first = room(new BlockPos(10, 2, 20), Rotation.CLOCKWISE_90, 3);
        var initial = new ShipAssembly(List.of(first), List.of());
        var free = new ShipAssembly.End(first.id(), "front");
        var target = assemblies.geometry(first).ports().get("front");
        assertEquals(Direction.EAST, target.face());
        assertEquals(new BlockPos(13, 2, 20), target.at());
        var candidate = room(BlockPos.ZERO, Rotation.NONE, 3);
        var offered = assemblies.snap(initial, free, candidate, "back").getFirst();
        assertTrue(offered.fits());
        assertEquals(Rotation.CLOCKWISE_90, offered.room().rotation());
        assertEquals(target.at(), offered.room().origin());
        var compiled = assemblies.compile(new ShipAssembly(List.of(first, offered.room()), List.of(offered.join())),
            "joined", 0);
        assertTrue(compiled.blueprint().blocks().stream().anyMatch(block ->
            block.offset().offset(compiled.corner()).equals(target.at()) && block.state().isAir()));
        var blocker = room(target.at().east(2), Rotation.CLOCKWISE_90, 3);
        var crowded = new ShipAssembly(List.of(first, blocker), List.of());
        var rejected = assemblies.snap(crowded, free, candidate, "back").getFirst();
        assertFalse(rejected.fits());
        assertTrue(rejected.problems().getFirst().contains("Room overlap"));
    }

    @Test
    public void routedNetSurvivesRotationAndParticipatesInDiff() {
        var first = room(BlockPos.ZERO, Rotation.NONE, 3);
        var second = room(new BlockPos(0, 0, 3), Rotation.CLOCKWISE_180, 3);
        var a = new ShipAssembly.End(first.id(), "back");
        var b = new ShipAssembly.End(second.id(), "back");
        var net = new ShipAssembly.Net(UUID.randomUUID(), "walk", List.of(a, b), List.of(
            new ShipAssembly.RouteCell(new BlockPos(0, 0, 1), Blocks.STONE.defaultBlockState()),
            new ShipAssembly.RouteCell(new BlockPos(0, 0, 2), Blocks.STONE.defaultBlockState())));
        var before = new ShipAssembly(List.of(first, second), List.of());
        var after = new ShipAssembly(before.rooms(), before.joins(), List.of(net));
        assertEquals(after, ShipAssembly.load(after.save()));
        assertTrue(assemblies.check(after, null, mod -> true).problems().isEmpty());
        assertEquals(2, assemblies.check(after, null, mod -> true).free().size());
        var compiled = assemblies.compile(after, "routed", 0);
        var original = assemblies.compile(before, "unrouted", 0);
        assertEquals(2, assemblies.diff(original, compiled).size());
        assertTrue(assemblies.diff(compiled, original).values().stream().allMatch(block -> block.state().isAir()));
        var rotated = compiled.blueprint().assembly().orElseThrow().rotated(Rotation.CLOCKWISE_90, BlockPos.ZERO);
        assertEquals(new BlockPos(-1, 0, 0), rotated.assembly().nets().getFirst().cells().getFirst().at());
    }

    @Test
    public void joinedConsumersWithoutPowerProduceOneHint() {
        var marked = Pattern.inline(ID, """
            def ports(site):
                return [port("drive", "shaft", "south", point(0, 0, 0))]
            def draw(site):
                return [blocks("drive", {point(0, 0, 0): "minecraft:stone"},
                               labels = ["rotation_consumer"])]
            """);
        var logic = new ShipAssemblies(id -> marked);
        var first = new ShipAssembly.Room(UUID.randomUUID(), ID, Chosen.defaults(marked.knobs()).save(),
            BlockPos.ZERO, Rotation.NONE);
        var second = new ShipAssembly.Room(UUID.randomUUID(), ID, Chosen.defaults(marked.knobs()).save(),
            BlockPos.ZERO, Rotation.CLOCKWISE_180);
        var join = new ShipAssembly.Join(new ShipAssembly.End(first.id(), "drive"),
            new ShipAssembly.End(second.id(), "drive"));
        var check = logic.check(new ShipAssembly(List.of(first, second), List.of(join)), null, mod -> true);
        assertTrue(check.problems().isEmpty());
        assertEquals(List.of(new ShipAssemblies.NetworkHint(join.first(), "unpowered")), check.hints());
    }

    @Test
    public void conflictingSourcesAreOnlyAHint() {
        var source = Pattern.inline(ID, """
            def ports(site):
                return [port("drive", "shaft", "south", point(0, 0, 0), spin = "clockwise")]
            def draw(site):
                return [blocks("drive", {point(0, 0, 0): "minecraft:stone"},
                               labels = ["rotation_source"])]
            """);
        var logic = new ShipAssemblies(id -> source);
        var first = new ShipAssembly.Room(UUID.randomUUID(), ID, Chosen.defaults(source.knobs()).save(),
            BlockPos.ZERO, Rotation.NONE);
        var second = new ShipAssembly.Room(UUID.randomUUID(), ID, Chosen.defaults(source.knobs()).save(),
            BlockPos.ZERO, Rotation.CLOCKWISE_180);
        var join = new ShipAssembly.Join(new ShipAssembly.End(first.id(), "drive"),
            new ShipAssembly.End(second.id(), "drive"));
        var check = logic.check(new ShipAssembly(List.of(first, second), List.of(join)), null, mod -> true);
        assertTrue(check.problems().isEmpty());
        assertEquals(List.of(new ShipAssemblies.NetworkHint(join.first(), "spin_conflict")), check.hints());
    }

    @Test
    public void ae2CanJoinDirectlyButIsNotRoutedYet() {
        var pattern = Pattern.inline(ID, """
            def ports(site):
                return [port("cable", "ae2", "south", point(0, 0, 0))]
            def draw(site):
                return [blocks("cable", {point(0, 0, 0): "minecraft:stone"})]
            """);
        var logic = new ShipAssemblies(id -> pattern);
        var first = new ShipAssembly.Room(UUID.randomUUID(), ID, Chosen.defaults(pattern.knobs()).save(),
            BlockPos.ZERO, Rotation.NONE);
        var second = new ShipAssembly.Room(UUID.randomUUID(), ID, Chosen.defaults(pattern.knobs()).save(),
            BlockPos.ZERO, Rotation.CLOCKWISE_180);
        var a = new ShipAssembly.End(first.id(), "cable");
        var b = new ShipAssembly.End(second.id(), "cable");
        var separated = new ShipAssembly.Room(second.id(), ID, second.knobs(), new BlockPos(0, 0, 4), second.rotation());
        var check = logic.inspect(new ShipAssembly(List.of(first, separated), List.of()), null, mod -> true);
        assertTrue(check.check().problems().isEmpty());
        assertTrue(check.assembly().nets().isEmpty());
        assertTrue(check.check().hints().contains(new ShipAssemblies.NetworkHint(a, "not_routed")));
        assertTrue(check.check().hints().contains(new ShipAssemblies.NetworkHint(b, "not_routed")));
        assertTrue(logic.check(new ShipAssembly(List.of(first, second), List.of(new ShipAssembly.Join(a, b))),
            null, mod -> true).hints().isEmpty());
    }

    @Test
    public void hoistJoinsVerticallyWithoutRouting() {
        var lift = Pattern.inline(ID, """
            def ports(site):
                return [port("top", "hoist", "up", point(0, 2, 0)),
                        port("bottom", "hoist", "down", point(0, 0, 0))]
            def draw(site):
                return [blocks("lift", {point(0, y, 0): "minecraft:stone" for y in range(3)})]
            """);
        var logic = new ShipAssemblies(id -> lift);
        var knobs = Chosen.defaults(lift.knobs()).save();
        var lower = new ShipAssembly.Room(UUID.randomUUID(), ID, knobs, BlockPos.ZERO, Rotation.NONE);
        var upper = new ShipAssembly.Room(UUID.randomUUID(), ID, knobs, BlockPos.ZERO, Rotation.NONE);
        var end = new ShipAssembly.End(lower.id(), "top");
        var snap = logic.snap(new ShipAssembly(List.of(lower), List.of()), end, upper, "bottom").getFirst();
        assertTrue(snap.problems().toString(), snap.fits());
        assertEquals(BlockPos.ZERO.above(2), snap.room().origin());
        var joined = new ShipAssembly(List.of(lower, snap.room()), List.of(snap.join()));
        var result = logic.inspect(joined, null, mod -> true);
        assertTrue(result.check().problems().isEmpty());
        assertTrue(result.assembly().nets().isEmpty());
    }
}
