package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import net.minecraft.network.chat.Component;

/**
 * One setting of one level in a table of groups and residents, drawn as in a sheet with merged cells: where a group
 * sets the value, its block of colour starts, and runs down over everyone under it who follows. Each cell paints its own
 * stretch of the block, as high as the line, so that a block has no seams wherever the lines are drawn.
 */
public final class LevelCell extends Label {
    private static final int HOVER = 0x30FFFFFF;
    private static final int OUTLINE = 0xFFF2F2F2;
    private static final int CORNER = 4;

    private int band;
    private boolean pointed;
    private boolean source;
    private boolean unsaved;

    public LevelCell() {
        setText(Component.empty());
        layout(layout -> layout.heightPercent(100).flexShrink(0));
        textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER).textAlignVertical(Vertical.CENTER)
            .textWrap(TextWrap.HIDE));
        addEventListener(UIEvents.MOUSE_ENTER, event -> pointed = true, true);
        addEventListener(UIEvents.MOUSE_LEAVE, event -> pointed = false, true);
    }

    /** The colour of the block it is in, or 0 for none. */
    public void band(int color) {
        band = color;
    }

    /** Outlined while a cell that takes its value from here is pointed at. */
    public void source(boolean source) {
        this.source = source;
    }

    /** Marked in the corner while it is changed but not saved. */
    public void unsaved(boolean unsaved) {
        this.unsaved = unsaved;
    }

    @Override
    public void drawBackgroundTexture(GUIContext context) {
        super.drawBackgroundTexture(context);
        fill(context, band);
        if (pointed) {
            fill(context, HOVER);
        }
    }

    private void fill(GUIContext context, int color) {
        if (color != 0) {
            context.graphics.fill(left(), top(), right(), bottom(), color);
        }
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        super.drawBackgroundAdditional(context);
        var graphics = context.graphics;
        if (source) {
            graphics.fill(left(), top(), right(), top() + 1, OUTLINE);
            graphics.fill(left(), bottom() - 1, right(), bottom(), OUTLINE);
            graphics.fill(left(), top(), left() + 1, bottom(), OUTLINE);
            graphics.fill(right() - 1, top(), right(), bottom(), OUTLINE);
        }
        if (unsaved) {
            for (int row = 0; row < CORNER; row++) {
                graphics.fill(right() - CORNER + row, top() + row, right(), top() + row + 1, Inks.BUSY);
            }
        }
    }

    private int left() {
        return Math.round(getPositionX());
    }

    private int top() {
        return Math.round(getPositionY());
    }

    private int right() {
        return Math.round(getPositionX() + getSizeWidth());
    }

    private int bottom() {
        return Math.round(getPositionY() + getSizeHeight());
    }
}
