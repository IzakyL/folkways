package io.github.izakyl.folkways.core.base;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ConfigBuilderTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();

    @Test
    public void savedOptionsSurviveReloadAndRetainUnknownKeys() throws IOException {
        var file = directory.getRoot().toPath().resolve("client.json");
        Files.writeString(file, "{\"other\":7}");
        var config = new ConfigBuilder(file);
        config.push("book");
        var invert = config.define("invert", false);
        config.pop();
        config.finish();
        assertFalse(invert.get());
        config.save(invert, true);
        assertTrue(invert.get());
        var next = new ConfigBuilder(file);
        assertEquals(7, next.defineInRange("other", 0, 0, 8).get().intValue());
        next.push("book");
        assertTrue(next.define("invert", false).get());
        next.pop();
        next.finish();
    }

    @Test
    public void invalidLimitsDoNotChangeTheFile() throws IOException {
        var file = directory.getRoot().toPath().resolve("settings.json");
        String invalid = "{\"budget\":999, \"haste\":[1.0, 0]}";
        Files.writeString(file, invalid);
        var config = new ConfigBuilder(file);
        assertThrows(IllegalArgumentException.class, () -> config.defineInRange("budget", 256, 1, 512));
        assertThrows(IllegalArgumentException.class, () -> config.<Number>defineList(
            "haste", List.of(1.0), () -> 1.0, v -> v instanceof Number n && n.doubleValue() > 0));
        assertEquals(invalid, Files.readString(file));
    }
}
