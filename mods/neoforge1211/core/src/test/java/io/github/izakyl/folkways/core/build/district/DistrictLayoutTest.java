package io.github.izakyl.folkways.core.build.district;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class DistrictLayoutTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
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
        var kind = DistrictKind.parse(ResourceLocation.parse("local:homes"), """
            layer = "base"
            lots = {"lotWidth": (8, 8), "lotDepth": (8, 8), "streetWidth": 3}
            roles = {"home": [
                variant("house", weight = 3, knobs = {"floors": (2, 4)}),
                variant("cottage", knobs = {"floors": (5, 6)}),
            ]}
            layout = [fill({"home": 1})]
            """);
        var original = DistrictLayout.variant(kind, "home", "", 42);
        assertEquals(original, DistrictLayout.variant(kind, "home", "", 42));

        var templates = new HashSet<ResourceLocation>();
        for (int i = 0; i < 32; i++) {
            var pick = DistrictLayout.variant(kind, "home", "", i * 1_000_003L);
            templates.add(pick.template());
            int floors = pick.knobs().getInt("floors");
            if (pick.template().getPath().equals("house")) {
                assertTrue(floors >= 2 && floors <= 4);
            } else {
                assertTrue(floors >= 5 && floors <= 6);
            }
        }
        assertEquals(Set.of(ResourceLocation.parse("local:house"), ResourceLocation.parse("local:cottage")), templates);
    }
}
