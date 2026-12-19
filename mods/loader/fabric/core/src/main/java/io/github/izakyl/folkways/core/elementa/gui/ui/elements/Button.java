package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.elementa.gui.texture.IGuiTexture;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.data.Horizontal;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEventListener;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

public class Button extends UIElement {
    public final Label text = new Label();
    private UIEventListener action;

    public Button() {
        layout(box -> box.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
            .justifyContent(AlignContent.CENTER).gapAll(2).height(18).paddingAll(2));
        text.addClass("__button_text__");
        text.setAllowHitTest(false);
        text.textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER));
        text.layout(box -> box.flexGrow(1).minWidth(0));
        addChildren(text);
        addEventListener(UIEvents.CLICK, event -> {
            if (isActive() && event.button == 0 && action != null) {
                action.handleEvent(event);
            }
        });
    }

    public Button setOnClick(UIEventListener handler) {
        action = handler;
        return this;
    }

    public Button setText(Component value) {
        text.setText(value).setDisplay(true);
        return this;
    }

    public Button setText(String value) {
        return setText(Component.literal(value));
    }

    public enum State {
        DEFAULT, HOVER, PRESSED
    }

    public State getState() {
        if (getModularUI() != null && getModularUI().isPressed(this)) {
            return State.PRESSED;
        }
        return isSelfOrChildHover() ? State.HOVER : State.DEFAULT;
    }

    public Button enableText() {
        text.setDisplay(true);
        return this;
    }

    public Button noText() {
        text.setDisplay(false);
        return this;
    }

    public Button textStyle(Consumer<Label.TextStyle> edit) {
        text.textStyle(edit);
        return this;
    }

    public Button addPreIcon(IGuiTexture image) {
        UIElement icon = new UIElement();
        icon.layout(box -> box.width(14).height(14).flexShrink(0));
        icon.style(style -> style.background(image));
        icon.setAllowHitTest(false);
        addChildAt(icon, 0);
        return this;
    }

    public Button buttonStyle(Consumer<ButtonStyle> edit) {
        ButtonStyle textures = new ButtonStyle();
        edit.accept(textures);
        style(style -> style.background(textures.base));
        addEventListener(UIEvents.MOUSE_ENTER, event -> style(style -> style.background(textures.hover)));
        addEventListener(UIEvents.MOUSE_LEAVE, event -> style(style -> style.background(textures.base)));
        addEventListener(UIEvents.MOUSE_DOWN, event -> style(style -> style.background(textures.pressed)));
        addEventListener(UIEvents.MOUSE_UP, event -> style(style -> style.background(textures.hover)));
        return this;
    }

    public static final class ButtonStyle {
        private IGuiTexture base;
        private IGuiTexture hover;
        private IGuiTexture pressed;

        public ButtonStyle baseTexture(IGuiTexture texture) {
            base = texture;
            return this;
        }

        public ButtonStyle hoverTexture(IGuiTexture texture) {
            hover = texture;
            return this;
        }

        public ButtonStyle pressedTexture(IGuiTexture texture) {
            pressed = texture;
            return this;
        }
    }
}
