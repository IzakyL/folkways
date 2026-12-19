package io.github.izakyl.folkways.core.elementa.gui.texture;

import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

public record SpriteTexture(ResourceLocation image) implements IGuiTexture {
    public static SpriteTexture of(String path) {
        return new SpriteTexture(Objects.requireNonNull(ResourceLocation.tryParse(path), path));
    }

    @Override
    public void draw(GUIContext context, float x, float y, float width, float height) {
        int left = Math.round(x);
        int top = Math.round(y);
        int wide = Math.round(x + width) - left;
        int high = Math.round(y + height) - top;
        if (wide > 0 && high > 0) {
            var graphics = context.graphics;
            graphics.blit(image, left, top, 0, 0, wide, high, wide, high);
        }
    }
}
