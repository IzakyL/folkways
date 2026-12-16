package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.DesignSource.Instance;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class ComposedTest {
    private static final ResourceLocation CHILD = ResourceLocation.parse("test:wall");
    private static final String WALL = """
        accepts = ["zone"]
        knobs = [count("height", 1, 8, default = 2)]
        def ports(site):
            return [port("end", "walk", "west", point(-1, 0, 0))]
        def draw(site):
            return [blocks("wall", {point(x - 1, y, 0): "minecraft:bricks"
                for x in range(site.zone.width) for y in range(site.count("height"))})]
        """;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    private static Drawn replay(String code) {
        var design = Pattern.parse(ResourceLocation.parse("test:design"), code,
            id -> id.equals(CHILD) ? Optional.of(WALL) : Optional.empty()).orElseThrow();
        return design.drawOn(new Commission(new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO),
            Chosen.defaults(design.knobs()), DesignPreview.FLOOR, Direction.NORTH, 0));
    }

    @Test
    public void replaysNamedAndEditedInstancesInOneDrawing() {
        var knobs = new CompoundTag();
        knobs.putInt("height", 4);
        var a = new Instance(CHILD, null, null, knobs, new Vec3i(3, 1, 1),
            new BlockPos(-3, 0, 2), Direction.NORTH, List.of());
        var b = new Instance(CHILD, WALL.replace("bricks", "stone"), null, new CompoundTag(),
            new Vec3i(2, 1, 1), new BlockPos(2, 0, 2), Direction.NORTH, List.of());
        Drawn result = replay(DesignSource.write(List.of(a, b)));
        assertTrue(result.toString(), result instanceof Drawn.Ready);
        var ready = (Drawn.Ready) result;
        assertEquals(a.origin(), ready.corner());
        assertEquals(2, ready.placed().size());
        assertEquals(a.origin(), ready.placed().getFirst().ports().getFirst().at());
        assertEquals(12, ready.draft().cells().stream().filter(cell -> cell.state().is(Blocks.BRICKS)).count());
        assertEquals(4, ready.draft().cells().stream().filter(cell -> cell.state().is(Blocks.STONE)).count());
        assertEquals(new Vec3i(7, 4, 1), ready.draft().extent().size());
    }

    @Test
    public void nestedLibrariesUseTheParentsResolverAndRecursionIsBounded() {
        String code = "def draw(site):\n    return [instance('test:panel')]\n";
        var panel = ResourceLocation.parse("test:panel");
        var kit = ResourceLocation.parse("test:kit");
        var files = Map.of(panel, """
            load("test:kit.star", "material")
            def draw(site):
                return [blocks("cap", {point(0, 0, 0): material})]
            """, kit, "material = 'minecraft:stone'\n");
        var design = Pattern.parse(CHILD, code, id -> Optional.ofNullable(files.get(id))).orElseThrow();
        var site = new Commission(new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO), Chosen.defaults(design.knobs()), 0);
        Drawn nested = design.drawOn(site);
        assertTrue(nested.toString(), nested instanceof Drawn.Ready);
        assertTrue(((Drawn.Ready) nested).draft().cells().getFirst().state().is(Blocks.STONE));

        var cyclic = Pattern.parse(CHILD, code, id -> Optional.of(code)).orElseThrow();
        Drawn refused = cyclic.drawOn(site);
        assertTrue(refused.toString(), refused instanceof Drawn.Refused failure
            && failure.why() == DraftRefusal.PATTERN_FAILED && failure.detail().contains("nested patterns"));
    }

    @Test
    public void attachUsesNamedFacesAndMovesPortsAlongWithTheCells() {
        Drawn result = replay("""
            def draw(site):
                a = instance("test:wall", at = point(3, 0, 0))
                b = instance("test:other", source = '''
            def ports(site):
                return [port("out", "walk", "east", point(0,0,0))]
            def draw(site):
                return [blocks("cap", {point(0,0,0): "minecraft:stone"})]
            ''')
                c = attach(a, "end", b, "out")
                if c.port("out").at.x != 2:
                    fail("port did not move")
                return [a, c, route([a], avoid = [c])]
            """);
        assertTrue(result.toString(), result instanceof Drawn.Ready);
        var ready = (Drawn.Ready) result;
        assertEquals(new BlockPos(2, 0, 0), ready.corner());
        assertEquals(ready.corner(), ready.placed().getLast().origin());
        assertEquals(ready.corner(), ready.placed().getLast().ports().getFirst().at());
    }

    @Test
    public void refusesAmbiguousGeometryAndInvalidParameters() {
        for (String expression : List.of(
                "instance('test:wall'), instance('test:wall')",
                "instance('test:wall', knobs = {'height': 42})",
                "instance('test:wall', knobs = {'missing': True})",
                "instance('test:wall', size = point(1,1,1), path = [point(0,0,0), point(2,0,0)])",
                "route([instance('test:wall')], type = 'shaft')",
                "route([instance('test:wall').port('end')])",
                "attach(instance('test:wall'), 'end', instance('test:wall'), 'end')",
                "route(['wall'])")) {
            assertTrue(expression, replay("def draw(site):\n    return [" + expression + "]\n") instanceof Drawn.Refused);
        }
    }
}
