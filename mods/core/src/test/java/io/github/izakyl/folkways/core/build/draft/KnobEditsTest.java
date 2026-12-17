package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.client.KnobEdits;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class KnobEditsTest {
    private static final ResourceLocation ID = ResourceLocation.parse("local:knobs");

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void defaultsReplayAndPreserveImplicitMaterialOptions() {
        String source = """
            accepts = ["zone"]
            knobs = [
                count("height", -2, 12, default = -1), # 窗
                flag("roof", icon = "minecraft:paper"),
                choice("style", [option("plain"), option("gable")], default = "plain"),
                items("floor", default = ["minecraft:stone", "#minecraft:planks"]),
            ]
            def draw(site):
                return [blocks("floor", {point(0, 0, 0): "minecraft:stone"})]
            """;
        var schema = Pattern.inline(ID, source).knobs();
        var knobs = KnobValues.of(schema);
        var before = knobs.save(schema);
        knobs.hold("floor", List.of(ItemFilter.tag(ResourceLocation.parse("minecraft:planks"))));
        var after = knobs.save(schema);
        after.putInt("height", 12);
        after.putBoolean("roof", true);
        after.putString("style", "pattern:gable");
        String changed = KnobEdits.apply(source, schema, before, after);
        assertTrue(changed.contains("default = 12), # 窗"));
        assertTrue(changed.contains("flag(\"roof\", default = True, icon = "));
        assertTrue(changed.contains("default = \"gable\""));
        assertTrue(changed.contains("items(\"floor\", [\"minecraft:stone\", \"#minecraft:planks\"], default = "));
        var reloaded = Pattern.inline(ID, changed).knobs();
        assertEquals(after, KnobValues.of(reloaded).save(reloaded));
    }

    @Test
    public void refusesComputedOrSharedDefaultsWithoutTouchingUnrelatedCalls() {
        var source = "knobs = [count('size', 1, 10, default = 2)]\n";
        var schema = Pattern.inline(ID, source + """
            accepts = ["zone"]
            def draw(site):
                return []
            """).knobs();
        var before = KnobValues.of(schema).save(schema);
        var after = before.copy();
        after.putInt("size", 3);
        assertEquals("knobs = [count('size', 1, 10, default = 3)]\n", KnobEdits.apply(source, schema, before, after));
        for (String ambiguous : List.of(source.replace("= 2", "= 1 + 1"), source + source,
                source.replace("knobs =", "other =") + "knobs = other", "knobs = [make('size')]")) {
            assertThrows(KnobEdits.Refused.class, () -> KnobEdits.apply(ambiguous, schema, before, after));
        }
    }
}
