package io.github.izakyl.folkways.core.elementa.gui.ui.event;

import io.github.izakyl.folkways.core.elementa.gui.texture.IGuiTexture;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.WidgetBoundary;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;

public final class UIEvent {
    public final String type;
    public UIElement target;
    public float x;
    public float y;
    public float dragStartX;
    public float dragStartY;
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
        public IGuiTexture preview;
        private float offsetX;
        private float offsetY;
        private float width = 16;
        private float height = 16;

        public DragHandler setDragTexture(float offsetX, float offsetY, float width, float height) {
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.width = width;
            this.height = height;
            return this;
        }

        public void draw(GUIContext context) {
            if (draggingObject != null) {
                context.drawTexture(preview, context.mouseX + offsetX, context.mouseY + offsetY, width, height);
            }
        }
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
