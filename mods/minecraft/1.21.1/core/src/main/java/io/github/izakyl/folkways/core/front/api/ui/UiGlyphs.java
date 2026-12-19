package io.github.izakyl.folkways.core.front.api.ui;

import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.ResourceLocation;

public final class UiGlyphs {
    private UiGlyphs() {
    }

    record Size(int width, int height) {
    }

    static Optional<Size> size(ResourceLocation sprite) {
        SpriteContents contents = Minecraft.getInstance().getGuiSprites().getSprite(sprite).contents();
        if (contents.name().equals(MissingTextureAtlasSprite.getLocation())) {
            return Optional.empty();
        }
        return Optional.of(new Size(contents.width(), contents.height()));
    }

    public static void draw(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height) {
        graphics.blitSprite(sprite, x, y, width, height);
    }
}
