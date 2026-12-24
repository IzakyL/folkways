package io.github.izakyl.folkways.core.elementa.gui.texture;

import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

public record SpriteTexture(ResourceLocation image, int color) implements IGuiTexture {
    public static SpriteTexture of(String path) {
        return new SpriteTexture(Objects.requireNonNull(ResourceLocation.tryParse(path), path), -1);
    }

    /** The same image tinted. */
    public SpriteTexture setColor(int tint) {
        return new SpriteTexture(image, tint);
    }

    @Override
    public void draw(GUIContext context, float x, float y, float width, float height) {
        int left = Math.round(x);
        int top = Math.round(y);
        int wide = Math.round(x + width) - left;
        int high = Math.round(y + height) - top;
        if (wide > 0 && high > 0) {
            var graphics = context.graphics;
            graphics.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
            graphics.blit(image, left, top, 0, 0, wide, high, wide, high);
            graphics.setColor(1f, 1f, 1f, 1f);
        }
    }
}
