package io.github.izakyl.folkways.core.elementa.gui.util;

import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvent;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.joml.Vector2f;

/** Move and size a floating desk window relative to the bounds at pointer down. */
public final class WindowDragHelper {
    public record Handle(int horizontal, int vertical) {
        boolean moves() {
            return horizontal == 0 && vertical == 0;
        }
    }

    private record Drag(UIEvent.DragHandler pointer, Handle handle, float mouseX, float mouseY,
                        float x, float y, float width, float height) {
    }

    private Drag drag;

    private WindowDragHelper() {
    }

    public static void setDragMove(UIElement title, UIElement frame, Predicate<UIEvent> begin,
            Consumer<UIEvent> changed) {
        new WindowDragHelper().listen(title, frame, 0, null, null, begin, (event, handle) -> true, changed);
    }

    public static void setBorderResize(UIElement surface, UIElement frame, float border, Vector2f minimum,
            Vector2f maximum, Predicate<UIEvent> begin, BiPredicate<UIEvent, Handle> allows,
            Consumer<UIEvent> changed) {
        new WindowDragHelper().listen(surface, frame, border, minimum, maximum, begin, allows, changed);
    }

    private static int edge(float position, float length, float border) {
        return position < border ? -1 : position >= length - border ? 1 : 0;
    }

    private void listen(UIElement surface, UIElement frame, float border, Vector2f minimum, Vector2f maximum,
            Predicate<UIEvent> begin, BiPredicate<UIEvent, Handle> allows, Consumer<UIEvent> changed) {
        surface.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            drag = null;
            if (event.button != 0) {
                return;
            }
            Handle handle = border == 0 ? new Handle(0, 0) : new Handle(
                edge(event.x - frame.getPositionX(), frame.getSizeWidth(), border),
                edge(event.y - frame.getPositionY(), frame.getSizeHeight(), border));
            if ((border > 0 && handle.moves()) || !allows.test(event, handle) || !begin.test(event)) {
                return;
            }
            drag = new Drag(event.dragHandler, handle, event.x, event.y,
                frame.getLayoutX(), frame.getLayoutY(), frame.getSizeWidth(), frame.getSizeHeight());
            // Resizing from the top edge takes priority over dragging the title.
            if (border > 0) {
                event.stopPropagation();
            }
        }, true);
        surface.addEventListener(UIEvents.MOUSE_MOVE, event -> {
            if (drag == null || event.dragHandler != drag.pointer) {
                return;
            }
            float dx = event.x - drag.mouseX;
            float dy = event.y - drag.mouseY;
            if (dx == 0 && dy == 0 && drag.pointer.draggingObject == null) {
                return;
            }
            // A stationary press must still click the buttons in the title bar.
            drag.pointer.draggingObject = drag;
            Handle handle = drag.handle;
            float width = drag.width;
            float height = drag.height;
            if (handle.horizontal != 0) {
                width = Math.max(minimum.x, Math.min(maximum.x, width + dx * handle.horizontal));
            }
            if (handle.vertical != 0) {
                height = Math.max(minimum.y, Math.min(maximum.y, height + dy * handle.vertical));
            }
            float left = drag.x + (handle.moves() ? dx : handle.horizontal < 0 ? drag.width - width : 0);
            float top = drag.y + (handle.moves() ? dy : handle.vertical < 0 ? drag.height - height : 0);
            frame.getLayout().left(left).top(top).width(width).height(height);
            UIElement parent = frame.getParent();
            frame.setBounds(left + (parent == null ? 0 : parent.getPositionX()),
                top + (parent == null ? 0 : parent.getPositionY()), width, height);
            changed.accept(event);
            event.stopPropagation();
        }, true);
        surface.addEventListener(UIEvents.MOUSE_UP, event -> drag = null, true);
    }
}
