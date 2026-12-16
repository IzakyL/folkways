package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import io.github.izakyl.folkways.core.front.api.ui.Inks;

/** A small square lamp in a status colour. */
final class Lamp extends UIElement {
    private final int color;

    Lamp(int color) {
        this.color = color;
        // Raised a pixel off the line's middle, to the middle of the font's capitals, which stand above it.
        layout(layout -> layout.width(7).height(7).flexShrink(0).marginBottom(2));
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        super.drawBackgroundAdditional(context);
        int x = Math.round(getPositionX()), y = Math.round(getPositionY());
        context.graphics.fill(x, y, x + 7, y + 7, Inks.KEY_TAB);
        context.graphics.fill(x + 1, y + 1, x + 6, y + 6, color);
    }
}
