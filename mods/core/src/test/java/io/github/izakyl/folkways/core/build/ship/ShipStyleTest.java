package io.github.izakyl.folkways.core.build.ship;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public final class ShipStyleTest {

    private static final ResourceLocation STYLE = ResourceLocation.parse("test:airship");
    private static final ResourceLocation CABIN = ResourceLocation.parse("test:cabin");
    private static final ResourceLocation ENGINE = ResourceLocation.parse("test:engine");
    private static final ResourceLocation WORKSHOP = ResourceLocation.parse("other:workshop");

    @Test
    public void offersOnlyModulesWithAllTheirRequiredMods() {
        var style = ShipStyle.parse(STYLE, """
            requires = ["sable", "simulated"]
            modules = {"cabin": [], "engine": ["create"], "other:workshop": ["create", "other"]}
            """);
        assertEquals(List.of(CABIN, ENGINE, WORKSHOP), style.modules());
        assertEquals(List.of(CABIN, ENGINE),
            style.available(Set.of("sable", "simulated", "create")::contains).orElseThrow().modules());
        assertEquals(List.of(CABIN, ENGINE, WORKSHOP),
            style.available(Set.of("sable", "simulated", "create", "other")::contains).orElseThrow().modules());
        assertTrue(style.available(Set.of("sable", "create", "other")::contains).isEmpty());
    }

    @Test
    public void listModulesHaveNoAdditionalRequirements() {
        var style = ShipStyle.parse(STYLE, """
            modules = ["cabin", "engine", "other:workshop"]
            """);
        assertEquals(List.of(CABIN, ENGINE, WORKSHOP), style.available(ignored -> false).orElseThrow().modules());
    }
}
