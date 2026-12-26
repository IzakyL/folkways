package io.github.izakyl.folkways.core.facility.api;

import java.util.List;
import java.util.Map;
import net.minecraft.nbt.Tag;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class DefinitionComponentsTest {

    @Test
    public void keepsItemTagTypesWhenReadingAConstraint() {
        var field = new DefinitionCodec.Field("components", Map.of(
            "power", 4, "enabled", true, "display", Map.of("Lore", List.of("A & B", "C"))));
        var tag = DefinitionComponents.components(field);
        assertTrue(tag.contains("power", Tag.TAG_INT));
        assertEquals(4, tag.getInt("power"));
        assertTrue(tag.contains("enabled", Tag.TAG_BYTE));
        assertEquals("A & B", tag.getCompound("display").getList("Lore", Tag.TAG_STRING).getString(0));
    }

    @Test
    public void mapsCartridgePowerToTheNativeForgeTag() {
        String power = "createbigcannons:power";
        var field = new DefinitionCodec.Field("components", Map.of(power, 4L));
        var tag = DefinitionComponents.components(field);
        assertEquals(1, tag.size());
        assertTrue(tag.contains("Power", Tag.TAG_INT));
        assertEquals(4, tag.getInt("Power"));
        assertThrows(IllegalArgumentException.class, () -> DefinitionComponents.components(
            new DefinitionCodec.Field("components", Map.of(power, 4, "Power", 3))));
        assertThrows(IllegalArgumentException.class, () -> DefinitionComponents.components(
            new DefinitionCodec.Field("components", Map.of(power, 1.5))));
    }

    @Test
    public void rejectsEmptyConstraintsAndHeterogeneousTagLists() {
        assertThrows(IllegalArgumentException.class,
            () -> DefinitionComponents.components(new DefinitionCodec.Field("components", Map.of())));
        var invalid = new DefinitionCodec.Field("components", Map.of("mixed", List.of(1, "two")));
        var error = assertThrows(IllegalArgumentException.class, () -> DefinitionComponents.components(invalid));
        assertEquals("components.mixed", error.getMessage());
    }
}
