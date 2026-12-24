package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.data.ScrollDisplay;
import io.github.izakyl.folkways.core.elementa.gui.ui.data.ScrollerMode;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import java.util.function.Consumer;

public final class ScrollerView extends UIElement {
    private static final float TRACK = 6;
    public final Scroller horizontalScroller = new Scroller(false);
    public final Scroller verticalScroller = new Scroller(true);
    public final UIElement viewContainer = new UIElement();
    public final UIElement viewPort = new UIElement() {
        @Override
        public float scrollX() {
            return horizontalScroller.getValue();
        }

        @Override
        public float scrollY() {
            return verticalScroller.getValue();
        }
    };
    /** LDLib2 wraps its view port in one more box, whose width pages may have to hold. Here it needs no holding. */
    public final UIElement verticalContainer = new UIElement();
    private final ScrollStyle style = new ScrollStyle();
    private UIElement reveal;

    public ScrollerView() {
        viewPort.addClass("__scroller_view_view-port__");
        viewPort.setOverflowVisible(false);
        viewPort.layout(box -> box.flexGrow(1).minHeight(0));
        viewContainer.layout(box -> box.flexShrink(0));
        viewPort.addChildren(viewContainer);
        addChildren(viewPort, verticalScroller, horizontalScroller);
        verticalScroller.layout(box -> box.positionType(TaffyPosition.ABSOLUTE)
            .width(TRACK).right(0).top(0).heightPercent(100));
        horizontalScroller.layout(box -> box.positionType(TaffyPosition.ABSOLUTE)
            .height(TRACK).left(0).bottom(0).widthPercent(100));
        setOverflowVisible(false);
        viewPort.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            Scroller bar = event.isShiftDown() || style.mode == ScrollerMode.HORIZONTAL
                ? horizontalScroller : verticalScroller;
            float old = bar.getValue();
            float amount = Math.max(style.min, Math.min(style.max, Math.abs(event.deltaY) * 16));
            bar.setValue(old - Math.signum(event.deltaY) * amount);
            if (old != bar.getValue()) {
                event.stopPropagation();
            }
        });
    }

    @Override
    public void setBounds(float x, float y, float width, float height) {
        super.setBounds(x, y, width, height);
        float contentWidth = viewContainer.getSizeWidth();
        float contentHeight = viewContainer.getSizeHeight();
        boolean vertical = style.mode != ScrollerMode.HORIZONTAL
            && visible(style.vertical, contentHeight, getContentHeight());
        boolean horizontal = style.mode != ScrollerMode.VERTICAL
            && visible(style.horizontal, contentWidth, getContentWidth() - (vertical ? TRACK : 0));
        if (horizontal && style.mode == ScrollerMode.BOTH) {
            vertical = visible(style.vertical, contentHeight, getContentHeight() - TRACK);
        }
        verticalScroller.setDisplay(vertical);
        horizontalScroller.setDisplay(horizontal);
        viewPort.layout(box -> box.paddingRight(verticalScroller.isDisplay() ? TRACK : 0).paddingBottom(horizontal ? TRACK : 0));
        verticalScroller.resize(contentHeight, getContentHeight() - (horizontal ? TRACK : 0));
        horizontalScroller.resize(contentWidth, getContentWidth() - (vertical ? TRACK : 0));
        if (reveal != null && reveal.getSizeHeight() > 0 && viewPort.getContentHeight() > 0) {
            float top = reveal.getPositionY() - viewContainer.getPositionY();
            float bottom = top + reveal.getSizeHeight();
            verticalScroller.setValue(Math.min(top, Math.max(verticalScroller.getValue(), bottom - viewPort.getContentHeight())));
            reveal = null;
        }
    }

    private static boolean visible(ScrollDisplay display, float total, float visible) {
        return display == ScrollDisplay.ALWAYS || display == ScrollDisplay.AUTO && total > visible + 0.5f;
    }

    public float getContainerHeight() {
        return viewContainer.getSizeHeight();
    }

    public void scrollToChild(UIElement child) {
        reveal = child;
    }

    public ScrollerView addScrollViewChild(UIElement child) {
        viewContainer.addChildren(child);
        return this;
    }

    public void clearAllScrollViewChildren() {
        viewContainer.clearAllChildren();
        reveal = null;
    }

    public ScrollerView viewPort(Consumer<UIElement> edit) {
        edit.accept(viewPort);
        return this;
    }

    public ScrollerView viewContainer(Consumer<UIElement> edit) {
        edit.accept(viewContainer);
        return this;
    }

    public ScrollerView scrollerStyle(Consumer<ScrollStyle> edit) {
        edit.accept(style);
        return this;
    }

    public static final class ScrollStyle {
        private ScrollerMode mode = ScrollerMode.VERTICAL;
        private ScrollDisplay vertical = ScrollDisplay.AUTO;
        private ScrollDisplay horizontal = ScrollDisplay.NEVER;
        private float min = 1;
        private float max = 60;

        public ScrollStyle mode(ScrollerMode value) {
            mode = value;
            return this;
        }

        public ScrollStyle verticalScrollDisplay(ScrollDisplay value) {
            vertical = value;
            return this;
        }

        public ScrollStyle horizontalScrollDisplay(ScrollDisplay value) {
            horizontal = value;
            return this;
        }

        public ScrollStyle minScrollPixel(float value) {
            min = value;
            return this;
        }

        public ScrollStyle maxScrollPixel(float value) {
            max = value;
            return this;
        }
    }
}
