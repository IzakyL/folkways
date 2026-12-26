package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.elementa.gui.texture.ColorRectTexture;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

public final class Toggle extends UIElement {
    public final Label text = new Label();
    public final Label toggleLabel = text;
    private final UIElement mark = new UIElement();
    private boolean on;
    private Consumer<Boolean> changed;

    public Toggle() {
        layout(box -> box.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(3));
        Button check = new Button().noText();
        check.addClass("__toggle_button__");
        check.layout(box -> box.width(14).height(14).flexShrink(0));
        mark.layout(box -> box.width(8).height(8));
        mark.style(style -> style.background(new ColorRectTexture(0xff6ba88a)));
        mark.setDisplay(false);
        check.addChildren(mark);
        // A picker attaches its row action to the label, including the space after short names.
        text.layout(box -> box.flexGrow(1).minWidth(0));
        addChildren(check, text);
        check.addEventListener(UIEvents.CLICK, event -> {
            if (event.button == 0 && isActive()) {
                setOn(!on, true);
            }
        });
    }

    public Toggle toggleLabel(Consumer<Label> edit) {
        edit.accept(text);
        return this;
    }

    public Toggle setText(Component value) {
        text.setText(value).setDisplay(true);
        return this;
    }

    public Toggle noText() {
        text.setDisplay(false);
        return this;
    }

    public boolean isOn() {
        return on;
    }

    public Toggle setOn(boolean value) {
        return setOn(value, true);
    }

    public Toggle setOn(boolean value, boolean notify) {
        if (on != value) {
            on = value;
            mark.setDisplay(value);
            if (notify && changed != null) {
                changed.accept(value);
            }
        }
        return this;
    }

    public Toggle setOnToggleChanged(Consumer<Boolean> handler) {
        changed = handler;
        return this;
    }

    public Toggle setOnToggle(Consumer<Boolean> handler) {
        return setOnToggleChanged(handler);
    }
}
