package io.github.izakyl.folkways.core.elementa.gui.ui.event;

import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.WidgetBoundary;

public final class UIEvent {
    public final String type;
    public UIElement target;
    public float x;
    public float y;
    public float deltaY;
    public int button;
    public int keyCode;
    public int codePoint;
    public int modifiers;
    public boolean stopped;
    public HoverTooltips hoverTooltips;
    public DragHandler dragHandler = new DragHandler();

    public static final class DragHandler {
        public Object draggingObject;
    }

    public UIEvent(String type, UIElement target) {
        this.type = type;
        this.target = target;
    }

    public static UIEvent create(String type) {
        return new UIEvent(type, null);
    }

    public void stopPropagation() {
        stopped = true;
    }

    public boolean isCtrlDown() {
        return (modifiers & WidgetBoundary.CONTROL) != 0;
    }

    public boolean isShiftDown() {
        return (modifiers & WidgetBoundary.SHIFT) != 0;
    }
}
