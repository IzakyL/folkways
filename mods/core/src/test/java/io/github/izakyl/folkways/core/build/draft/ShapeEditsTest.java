package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.client.ShapeEdits;
import io.github.izakyl.folkways.core.build.draft.client.ShapeEdits.Axis;
import io.github.izakyl.folkways.core.build.draft.client.ShapeEdits.Refused;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class ShapeEditsTest {
    private static final String FILE = "local:rewrite";

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    private static List<ShapeTrace> draw(String source) {
        var pattern = Pattern.inline(ResourceLocation.parse(FILE), source);
        var zone = new Hint.Zone(BlockPos.ZERO, new BlockPos(4, 0, 0));
        var ready = pattern.drawOn(new Commission(zone, Chosen.defaults(pattern.knobs()), DesignPreview.FLOOR,
            Direction.NORTH, 0));
        assertTrue(ready.toString(), ready instanceof Drawn.Ready);
        return ((Drawn.Ready) ready).shapes();
    }

    @Test
    public void changesOnlyTheSelectedIntegerAndPreservesTheExpressionOnAppend() {
        String source = """
            accepts = ["zone"]
            def draw(site):
                room = site.zone.at(x = -2).sized(width = 2, height = site.zone.width)  # width = 2
                return [part("pillar", room, ["minecraft:stone"])]
            """;
        var trace = draw(source);
        var node = trace.getFirst();
        String resized = ShapeEdits.change(source, FILE, trace, node, false, Axis.WIDTH, 1, false);
        assertEquals(source.replace("width = 2,", "width = 3,"), resized);
        assertEquals(3, draw(resized).getFirst().scope().orElseThrow().size().getX());
        assertEquals(source.replace("x = -2", "x = 1"),
            ShapeEdits.change(source, FILE, trace, node, false, Axis.X, 3, false));
        assertThrows(Refused.class, () -> ShapeEdits.change(source, FILE, trace, node, false, Axis.HEIGHT, 1, false));
        String grown = ShapeEdits.change(source, FILE, trace, node, false, Axis.HEIGHT, 1, true);
        assertTrue(grown.contains("height = site.zone.width"));
        assertEquals(6, draw(grown).getFirst().scope().orElseThrow().size().getY());
        assertThrows(Refused.class, () -> ShapeEdits.change(source, FILE, trace, node, false, Axis.WIDTH, -2, false));
        assertThrows(Refused.class, () -> ShapeEdits.validate(source, "local:other", trace, node, true));
    }

    @Test
    public void repeatedRuleCallRequiresAnExplicitScopeAndAUniqueParameter() {
        String source = """
            accepts = ["zone"]
            def bay(site, scope):
                return [part("wall", scope, ["minecraft:stone"])]
            BAY = rule("bay", bay)
            def draw(site):
                return [BAY(site.zone.at(y = i).rotate(0)) for i in range(2)]
            """;
        var trace = draw(source);
        var node = trace.getFirst();
        assertThrows(Refused.class, () -> ShapeEdits.change(source, FILE, trace, node, false, Axis.TURN, 1, true));
        String turned = ShapeEdits.change(source, FILE, trace, node, true, Axis.TURN, 1, false);
        assertEquals(source.replace("rotate(0)", "rotate(1)"), turned);
        assertTrue(draw(turned).stream().allMatch(shape -> shape.scope().orElseThrow().size().getZ() == 5));
    }

    @Test
    public void fixedSplitConservesSpanAndRefusesSharedUpstreamChangesByDefault() {
        String source = """
            accepts = ["zone"]
            def draw(site):
                bays = split(site.zone, "x", [2, 3])
                return [part("left", bays[0], ["minecraft:stone"]), part("right", bays[1], ["minecraft:stone"])]
            """;
        var trace = draw(source);
        var node = trace.getFirst();
        assertThrows(Refused.class, () -> ShapeEdits.split(source, FILE, trace, node, false, 0, 1));
        assertEquals(1, ShapeEdits.splitCount(source, FILE, trace, node, true));
        assertThrows(Refused.class, () -> ShapeEdits.split(source, FILE, trace, node, true, 0, 3));
        String changed = ShapeEdits.split(source, FILE, trace, node, true, 0, 1);
        assertEquals(source.replace("[2, 3]", "[3, 2]"), changed);
        assertEquals(3, draw(changed).getFirst().scope().orElseThrow().size().getX());
    }

    @Test
    public void aliasTargetsThePrimitiveScopeAndConflictingArgumentsNeverGuess() {
        String source = """
            accepts = ["zone"]
            def draw(site):
                make = part
                return [make("pillar", site.zone.at(x = 1).at(x = 2), ["minecraft:stone"])]
            """;
        var trace = draw(source);
        var node = trace.getFirst();
        assertThrows(Refused.class, () -> ShapeEdits.change(source, FILE, trace, node, true, Axis.X, 1, false));
        String moved = ShapeEdits.change(source, FILE, trace, node, false, Axis.X, 3, true);
        assertTrue(moved.contains("make(\"pillar\", (site.zone.at(x = 1).at(x = 2)).at(x = 3)"));
        assertEquals(1, draw(moved).size());
    }
}
