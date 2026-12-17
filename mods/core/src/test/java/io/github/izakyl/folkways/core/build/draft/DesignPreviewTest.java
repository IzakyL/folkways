package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictLayout;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Part;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Samples;
import io.github.izakyl.folkways.core.build.draft.client.DesignAssistant;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.work.api.Joint;
import java.util.HashSet;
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
        var samples = Samples.DEFAULT;
        var district = DesignPreview.district(kind, knobs, 48, 48, Set.of(), samples, library, 0L);
        assertEquals(house.id(), district.lots().getFirst().pick().orElseThrow().template());
        var draft = district.draft();
        assertTrue(draft.cells().stream().anyMatch(c -> c.offset().getY() == 1 && c.state().is(Blocks.STONE)));
        var custom = samples.choose("home", other.id());
        var changed = DesignPreview.district(kind, knobs, 48, 48, Set.of(), custom, library, 0L).draft();
        assertTrue(changed.cells().stream().anyMatch(c -> c.state().is(Blocks.GOLD_BLOCK)));
        var hidden = DesignPreview.district(kind, knobs, 48, 48, Set.of(),
            new Samples(false, custom.choices(), Map.of(), Map.of()), library, 0L).draft();
        assertEquals(48 * 48, hidden.cells().size());
        assertEquals(1, hidden.extent().size().getY());
    }

    private record Neighborhood(DistrictKind kind, Map<ResourceLocation, Pattern> library) {
        DesignPreview.District preview(long seed, Samples samples) {
            // A straight street between two rows of fixed-size lots keeps the cells stable across seeds.
            return DesignPreview.district(kind, new CompoundTag(), 19, 16, Set.of(), samples, library, seed);
        }
    }

    private static Neighborhood neighborhood() {
        var kind = DistrictKind.parse(ResourceLocation.parse("local:homes"), """
            layer = "base"
            lots = {"lotWidth": (8, 8), "lotDepth": (8, 8), "streetWidth": 3}
            roles = {"home": [
                variant("house", weight = 3, knobs = {"floors": (2, 4)}),
                variant("cottage", knobs = {"floors": (5, 6)}),
            ]}
            layout = [fill({"home": 1})]
            """);
        String script = """
            accepts = ["zone"]
            footprint = footprint(width = (8, 16), depth = (8, 16), front = "street")
            knobs = [count("floors", 1, 6, default = 1)]
            def draw(site):
                material = "minecraft:stone" if site.count("floors") > 1 else "minecraft:dirt"
                return [blocks("piece", {point(0, 0, 0): material})]
            """;
        var house = Pattern.inline(ResourceLocation.parse("local:house"), script);
        var cottage = Pattern.inline(ResourceLocation.parse("local:cottage"), script);
        return new Neighborhood(kind, Map.of(house.id(), house, cottage.id(), cottage));
    }

    @Test
    public void variantDrawsChoiceAndFlagOptions() {
        var kind = DistrictKind.parse(ResourceLocation.parse("local:options"), """
            layer = "base"
            roles = {"home": [variant("{style}/house", knobs = {"occupants": ["2", "4"], "lit": [True]})]}
            """);
        var draw = DistrictLayout.variant(kind, "home", "minecraft:timber", 42);
        assertEquals(ResourceLocation.parse("local:timber/house"), draw.template());
        assertTrue(Set.of("2", "4").contains(draw.knobs().getString("occupants")));
        assertTrue(draw.knobs().getBoolean("lit"));
    }

    @Test
    public void seededLotsDrawTheirOwnTemplateAndKnobs() {
        var homes = neighborhood();
        var original = homes.preview(42, Samples.DEFAULT);
        assertEquals(original.lots(), homes.preview(42, Samples.DEFAULT).lots());
        assertTrue(original.lots().size() > 1);
        assertEquals(original.lots().size(), original.draft().cells().stream()
            .filter(c -> c.state().is(Blocks.STONE)).count());

        var templates = new HashSet<ResourceLocation>();
        for (int i = 0; i < 32; i++) {
            var lot = homes.preview(i * 1_000_003L, Samples.DEFAULT).lots().getFirst();
            assertEquals(new Cell(lot.rect().x(), lot.rect().z()), lot.key());
            var pick = lot.pick().orElseThrow();
            templates.add(pick.template());
            int floors = pick.knobs().getInt("floors");
            if (pick.template().getPath().equals("house")) {
                assertTrue(floors >= 2 && floors <= 4);
            } else {
                assertTrue(floors >= 5 && floors <= 6);
            }
        }
        assertEquals(homes.library().keySet(), templates);
    }

    @Test
    public void lockedPickSurvivesReseedingAndOverridesRoleChoice() {
        var homes = neighborhood();
        var first = homes.preview(42, Samples.DEFAULT).lots().getFirst();
        var pick = first.pick().orElseThrow();
        var other = homes.library().keySet().stream()
            .filter(id -> !id.equals(pick.template())).findFirst().orElseThrow();
        var chosen = Samples.DEFAULT.choose("home", other);
        var key = first.key().move(Direction.EAST);
        var locked = chosen.lock(key, pick);
        var kept = homes.preview(73, locked).lots().getFirst();
        assertTrue(kept.locked());
        assertEquals(first.pick(), kept.pick());
        assertEquals(chosen, locked.unlock(key));
        var unlocked = homes.preview(73, chosen).lots().getFirst().pick().orElseThrow();
        assertEquals(other, unlocked.template());
        assertTrue(unlocked.knobs().getInt("floors") > 1);
    }

    @Test
    public void missingSamplesFallBackOrLeaveTheParcelColored() {
        var homes = neighborhood();
        var cottage = ResourceLocation.parse("local:cottage");
        var limited = new Neighborhood(homes.kind(), Map.of(cottage, homes.library().get(cottage)));
        var samples = Samples.DEFAULT.choose("home", ResourceLocation.parse("local:house"));
        var pick = limited.preview(42, samples).lots().getFirst().pick().orElseThrow();
        assertEquals(cottage, pick.template());
        assertTrue(pick.knobs().getInt("floors") >= 5);
        var empty = new Neighborhood(homes.kind(), Map.of()).preview(42, samples);
        assertEquals("home", empty.lots().getFirst().role());
        assertTrue(empty.lots().getFirst().pick().isEmpty());
        assertEquals(1, empty.draft().extent().size().getY());
    }

    @Test
    public void lockedKnobsAreSnapshots() {
        var tag = new CompoundTag();
        tag.putInt("floors", 3);
        var pick = new DesignPreview.Pick(ResourceLocation.parse("local:house"), tag);
        var key = new Cell(0, 0);
        var samples = Samples.DEFAULT.lock(key, pick);
        tag.putInt("floors", 4);
        pick.knobs().putInt("floors", 5);
        assertEquals(3, samples.locked().get(key).knobs().getInt("floors"));
        assertEquals(samples, Samples.DEFAULT.lock(key, new DesignPreview.Pick(pick.template(), pick.knobs())));
    }

    @Test
    public void swappingOnlyRerollsOneLot() {
        var homes = neighborhood();
        var samples = Samples.DEFAULT;
        var lots = homes.preview(42, samples).lots();
        var first = lots.getFirst();
        var changed = lots;
        // A weighted draw can repeat a pick.
        for (int i = 0; i < 16 && first.pick().equals(changed.getFirst().pick()); i++) {
            samples = samples.swap(first.key());
            changed = homes.preview(42, samples).lots();
            assertEquals(lots.subList(1, lots.size()), changed.subList(1, changed.size()));
        }
        assertNotEquals(first.pick(), changed.getFirst().pick());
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
