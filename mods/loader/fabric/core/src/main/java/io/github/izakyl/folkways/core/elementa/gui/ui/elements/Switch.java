package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;

/** A knob in a groove; the groove is drawn as pressed while the switch is on. */
public final class Switch extends UIElement {
    private boolean on;
    private BooleanConsumer changed;

    public Switch() {
        layout(box -> box.width(20).height(12));
        addEventListener(UIEvents.CLICK, event -> {
            if (event.button == 0 && isActive()) {
                setOn(!on);
            }
        });
    }

    public boolean isOn() {
        return on;
    }

    public Switch setOn(boolean value) {
        return setOn(value, true);
    }

    public Switch setOn(boolean value, boolean notify) {
        if (on != value) {
            on = value;
            if (notify && changed != null) {
                changed.accept(value);
            }
        }
        return this;
    }

    public Switch setOnSwitchChanged(BooleanConsumer handler) {
        changed = handler;
        return this;
    }

    @Override
    public void drawBackgroundTexture(GUIContext context) {
        context.drawTexture(getStyle().background(false, on), getPositionX(), getPositionY(), getSizeWidth(),
            getSizeHeight());
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        float side = getContentHeight();
        context.drawTexture(getStyle().texture(on ? "mark-background" : "unmark-background"),
            on ? getContentX() + getContentWidth() - side : getContentX(), getContentY(), side, side);
    }
}
