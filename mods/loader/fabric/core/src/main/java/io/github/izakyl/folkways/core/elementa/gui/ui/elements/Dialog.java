package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.elementa.gui.texture.ColorRectTexture;
import io.github.izakyl.folkways.core.elementa.gui.ui.ModularUI;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;

public final class Dialog extends UIElement {
    public final UIElement overlay = new UIElement();
    public final UIElement titleBar = new UIElement();
    private final UIElement buttons = new UIElement();
    private final UIElement content = new UIElement();
    private boolean outside = true;
    private Runnable closed;

    public Dialog() {
        layout(box -> box.positionType(TaffyPosition.ABSOLUTE).left(0).top(0).widthPercent(100).heightPercent(100));
        overlay.addClass("panel_bg");
        overlay.layout(box -> box.positionType(TaffyPosition.ABSOLUTE).paddingAll(4).gapAll(4));
        overlay.style(style -> style.background(new ColorRectTexture(0xf5222726)));
        titleBar.addClass("__dialog_title__");
        titleBar.layout(box -> box.flexDirection(FlexDirection.ROW).flexShrink(0));
        content.layout(box -> box.flexGrow(1).minHeight(0));
        buttons.addClass("__dialog_button-container__");
        buttons.layout(box -> box.flexDirection(FlexDirection.ROW).justifyContent(AlignContent.FLEX_END)
            .flexShrink(0).gapAll(4));
        overlay.addChildren(titleBar, content, buttons);
        addChildren(overlay);
        addEventListener(UIEvents.CLICK, event -> {
            if (event.target == this && outside) {
                close();
            }
            event.stopPropagation();
        });
    }

    public Dialog addContent(UIElement child) {
        content.addChildren(child);
        return this;
    }

    public Dialog addButton(Button button) {
        buttons.addChildren(button);
        return this;
    }

    public Dialog windowMode(float x, float y, float width, float height) {
        overlay.layout(box -> box.left(x).top(y).width(width).height(height));
        return this;
    }

    public Dialog setClickOutsideClose(boolean value) {
        outside = value;
        return this;
    }

    public Dialog setOnClose(Runnable handler) {
        closed = handler;
        return this;
    }

    public Dialog darkenBackground() {
        style(style -> style.background(new ColorRectTexture(0x66000000)));
        return this;
    }

    public Dialog show(ModularUI ui) {
        ui.root().addChildren(this);
        ui.setFocus(this);
        return this;
    }

    public void close() {
        if (getParent() != null) {
            getParent().removeChild(this);
            if (closed != null) {
                closed.run();
            }
        }
    }
}
