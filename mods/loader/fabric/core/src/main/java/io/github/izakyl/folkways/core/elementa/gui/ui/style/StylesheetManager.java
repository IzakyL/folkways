package io.github.izakyl.folkways.core.elementa.gui.ui.style;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

public final class StylesheetManager {
    public static final StylesheetManager INSTANCE = new StylesheetManager();
    public static final ResourceLocation MC = PlatformIds.vanilla("default");
    private static final Stylesheet DEFAULTS = new Stylesheet(List.of());

    private StylesheetManager() {
    }

    public Stylesheet getStylesheetSafe(ResourceLocation id) {
        if (MC.equals(id)) {
            return DEFAULTS;
        }
        var resource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) {
            return DEFAULTS;
        }
        try (var stream = resource.get().open()) {
            return Stylesheet.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException invalid) {
            return DEFAULTS;
        }
    }
}
