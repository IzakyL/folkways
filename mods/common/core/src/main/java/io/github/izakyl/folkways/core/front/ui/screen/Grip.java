package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;

/** The six dots before a line that can be dragged: quiet, bright under the pointer, and marked while it is picked. */
final class Grip extends UIElement {
    static final int WIDTH = 9;
    private static final int DOT = 2;
    private static final int STEP = 4;
    private boolean picked;

    Grip() {
        layout(layout -> layout.width(WIDTH).height(Rows.ROW_HEIGHT - 2).flexShrink(0));
    }

    void picked(boolean picked) {
        this.picked = picked;
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        super.drawBackgroundAdditional(context);
        int ink = picked ? Inks.SELECTED : isSelfOrChildHover() ? Inks.TITLE : Inks.PALE;
        int left = Math.round(getPositionX()) + (WIDTH - STEP - DOT) / 2;
        int top = Math.round(getPositionY() + (getSizeHeight() - 2 * STEP - DOT) / 2);
        for (int dot = 0; dot < 6; dot++) {
            int x = left + dot % 2 * STEP;
            int y = top + dot / 2 * STEP;
            context.graphics.fill(x, y, x + DOT, y + DOT, ink);
        }
    }
}
