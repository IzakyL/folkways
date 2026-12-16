package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class ShapeTraceTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void iterationsHaveDistinctOwnersButShareTheirCallSite() {
        var id = ResourceLocation.parse("local:row");
        var pattern = Pattern.inline(id, """
            accepts = ["zone"]
            def bay(site, scope):
                return [part("wall", scope, ["minecraft:stone"])]
            BAY = rule("bay", bay)
            def draw(site):
                return [BAY(site.zone.at(x = i)) for i in range(2)]
            """);
        var zone = new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO);
        var settings = Chosen.defaults(pattern.knobs());
        var result = pattern.drawOn(new Commission(zone, settings, DesignPreview.FLOOR, Direction.NORTH, 0));
        assertTrue(result.toString(), result instanceof Drawn.Ready);
        var ready = (Drawn.Ready) result;
        var tree = ready.shapes();
        assertEquals(4, tree.size());
        assertEquals("", tree.getFirst().parent());
        assertEquals(id.toString(), tree.getFirst().location().file());
        assertEquals(6, tree.getFirst().location().line());
        assertEquals(tree.getFirst().location(), tree.get(1).location());
        for (int i = 0; i < 2; i++) {
            var child = tree.get(i + 2);
            assertEquals(tree.get(i).path(), child.parent());
            assertEquals(tree.get(i).scope().orElseThrow(), child.scope().orElseThrow());
            assertEquals(3, child.location().line());
            assertEquals("wall", child.role());
        }
        assertEquals(Set.of(tree.get(2).path(), tree.get(3).path()), ready.draft().cells().stream()
            .map(cell -> cell.source().path()).collect(Collectors.toSet()));
        var built = (Drawn.Ready) pattern.drawOn(new Commission(zone, settings, 0));
        assertTrue(built.shapes().isEmpty());
    }
}
