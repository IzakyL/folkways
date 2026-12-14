package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Part;
import io.github.izakyl.folkways.core.build.draft.client.DesignAssistant;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.work.api.Joint;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class DesignPreviewTest {
    private static final BlockPos ZERO = BlockPos.ZERO;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void districtShowsStyleOrSampleOverrideAboveParcels() {
        var kind = DistrictKind.parse(ResourceLocation.parse("local:sample"), """
            layer = "base"
            lots = {"lotWidth": (8, 16), "lotDepth": (8, 16), "lotAreaMax": 256,
                    "streetWidth": 3, "streetSpacing": 32}
            roles = {"home": "{style}/house"}
            layout = [fill({"home": 1})]
            """);
        String script = """
            accepts = ["zone"]
            footprint = footprint(width = (8, 16), depth = (8, 16), front = "street")
            def draw(site):
                return [blocks("piece", {point(0, 0, 0): "minecraft:stone"})]
            """;
        var house = Pattern.inline(ResourceLocation.parse("local:timber/house"), script);
        var other = Pattern.inline(ResourceLocation.parse("custom:cottage"), script.replace("stone", "gold_block"));
        var library = Map.of(house.id(), house, other.id(), other);
        var knobs = new CompoundTag();
        knobs.putString("style", "minecraft:timber");
        var samples = DesignPreview.Samples.DEFAULT;
        var draft = DesignPreview.district(kind, knobs, 48, 48, Set.of(), samples, library);
        assertTrue(draft.cells().stream().anyMatch(c -> c.offset().getY() == 1 && c.state().is(Blocks.STONE)));
        var custom = samples.choose("home", other.id());
        var changed = DesignPreview.district(kind, knobs, 48, 48, Set.of(), custom, library);
        assertTrue(changed.cells().stream().anyMatch(c -> c.state().is(Blocks.GOLD_BLOCK)));
        var hidden = DesignPreview.district(kind, knobs, 48, 48, Set.of(),
            new DesignPreview.Samples(false, custom.choices()), library);
        assertEquals(48 * 48, hidden.cells().size());
        assertEquals(1, hidden.extent().size().getY());
    }

    @Test
    public void combinesNegativeOffsetsWithoutLosingGlueOrSources() {
        var source = new Draft.Source("roof", "beam", List.of("top"));
        var beam = new Draft(Extent.of(2, 1, 1).orElseThrow(), List.of(
            new Draft.Cell(ZERO, Blocks.OAK_LOG.defaultBlockState(), source),
            new Draft.Cell(ZERO.east(), Blocks.OAK_LOG.defaultBlockState())), List.of(new Joint(ZERO, ZERO.east())));
        var first = new Part(beam, ZERO.west(2));
        var second = new Part(beam, ZERO);
        var draft = DesignPreview.combine(List.of(first, second));
        assertEquals(4, draft.extent().size().getX());
        assertEquals(source, draft.cells().getFirst().source());
        assertEquals(new Joint(ZERO.east(2), ZERO.east(3)), draft.joints().getLast());
        assertThrows(IllegalArgumentException.class, () -> DesignPreview.combine(List.of(first, first)));
    }

    @Test
    public void editorRejectsStaleAndOutOfRangeProposals() {
        var icon = ResourceLocation.parse("minecraft:stone");
        var schema = new Schema(List.of(new Schema.Setting.Count("height", "", icon, 1, 12, 4)));
        var values = KnobValues.of(schema);
        var edit = new JsonObject();
        edit.addProperty("revision", "version");
        assertTrue(DesignAssistant.matches(edit, "version"));
        assertTrue(!DesignAssistant.matches(edit, "later"));
        var knobs = new JsonObject();
        knobs.addProperty("height", 9);
        DesignAssistant.adjust(schema, values, knobs);
        assertEquals(9, values.count("height"));
        knobs.addProperty("height", 13);
        assertThrows(IllegalArgumentException.class, () -> DesignAssistant.adjust(schema, values, knobs));
        assertEquals(9, values.count("height"));
    }

    @Test
    public void handlesAndPortsShareTheDrawingClosure() {
        Pattern pattern = Pattern.inline(ResourceLocation.parse("local:test"), """
            knobs = [count("height", 1, 12, default = 4)]
            offset = 2
            def top(site):
                return point(0, site.count("height") + offset, 0)
            def handles(site):
                return {"height": top(site)}
            def ports(site):
                return [port("exit", "walk", "north", top(site))]
            def draw(site):
                return [blocks("test", {top(site): "minecraft:stone"})]
            """);
        var site = new Commission(new Hint.Zone(ZERO, ZERO.east(10)), Chosen.defaults(pattern.knobs()),
            DesignPreview.FLOOR, Direction.NORTH, 0);
        assertEquals("height", pattern.controls(site).get(ZERO.above(6)).key());
        assertEquals(ZERO.above(6), pattern.portsAt(site).getFirst().at());
        assertTrue(pattern.drawOn(site) instanceof Drawn.Ready);
    }
}
