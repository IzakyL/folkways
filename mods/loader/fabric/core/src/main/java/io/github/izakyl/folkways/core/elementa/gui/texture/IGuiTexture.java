package io.github.izakyl.folkways.core.elementa.gui.texture;

import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;

@FunctionalInterface
public interface IGuiTexture {
    void draw(GUIContext context, float x, float y, float width, float height);

    default IGuiTexture copy() {
        return this;
    }
}
