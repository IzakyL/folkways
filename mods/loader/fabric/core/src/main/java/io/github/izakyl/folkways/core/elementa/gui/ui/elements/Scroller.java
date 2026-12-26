package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvent;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class Scroller extends UIElement {
    public final UIElement scrollContainer = new UIElement();
    public final Button scrollBar = new Button().noText();
    private final boolean vertical;
    private final List<Consumer<Float>> listeners = new ArrayList<>();
    private float value;
    private float range;
    private float travel;
    private float grip;

    Scroller(boolean vertical) {
        this.vertical = vertical;
        scrollContainer.addClass("__scroller_scroll_container__");
        scrollBar.addClass("__scroller_scroll_bar__");
        scrollContainer.layout(box -> box.widthPercent(100).heightPercent(100));
        scrollBar.layout(box -> box.positionType(TaffyPosition.ABSOLUTE).paddingAll(0));
        scrollContainer.addChildren(scrollBar);
        addChildren(scrollContainer);
        addEventListener(UIEvents.MOUSE_DOWN, event -> {
            float position = pointer(event);
            grip = event.target == scrollBar ? position - offset() : (track() - travel) / 2;
            seek(position);
        });
        addEventListener(UIEvents.MOUSE_MOVE, event -> {
            if (event.button == 0) {
                seek(pointer(event));
            }
        });
    }

    private float pointer(UIEvent event) {
        return vertical ? event.y - getPositionY() : event.x - getPositionX();
    }

    private float track() {
        return vertical ? getSizeHeight() : getSizeWidth();
    }

    private float offset() {
        return range == 0 ? 0 : value / range * travel;
    }

    private void seek(float position) {
        setValue(travel == 0 ? 0 : (position - grip) / travel * range);
    }

    public float getValue() {
        return value;
    }

    public void setValue(float pixels) {
        float next = Math.max(0, Math.min(range, pixels));
        if (next != value) {
            value = next;
            for (Consumer<Float> listener : List.copyOf(listeners)) {
                listener.accept(getNormalizedValue());
            }
        }
    }

    /** From 0 at the start to 1 at the end. */
    public float getNormalizedValue() {
        return range == 0 ? 0 : value / range;
    }

    public void setNormalizedValue(float part) {
        setValue(part * range);
    }

    /** Hears where the bar stands, as {@link #getNormalizedValue} tells it, each time it moves. */
    public void registerValueListener(Consumer<Float> listener) {
        listeners.add(listener);
    }

    void resize(float total, float viewport) {
        range = Math.max(0, total - viewport);
        setValue(value);
        float length = track();
        float thumb = total <= 0 ? length : Math.max(7, length * viewport / total);
        travel = Math.max(0, length - thumb);
        if (vertical) {
            scrollBar.layout(box -> box.top(offset()).left(0).widthPercent(100).height(thumb));
        } else {
            scrollBar.layout(box -> box.left(offset()).top(0).heightPercent(100).width(thumb));
        }
    }
}
