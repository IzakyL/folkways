package io.github.izakyl.folkways.core.elementa.gui.texture;

import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import io.github.izakyl.folkways.core.elementa.gui.util.DrawerHelper;

public record ColorRectTexture(int color) implements IGuiTexture {
    @Override
    public void draw(GUIContext context, float x, float y, float width, float height) {
        if (color >>> 24 != 0) {
            DrawerHelper.drawSolidRect(context.graphics, x, y, width, height, color);
        }
    }
}
