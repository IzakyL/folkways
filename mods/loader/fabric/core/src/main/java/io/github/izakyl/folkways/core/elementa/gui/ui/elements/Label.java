package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.data.Horizontal;
import io.github.izakyl.folkways.core.elementa.gui.ui.data.TextWrap;
import io.github.izakyl.folkways.core.elementa.gui.ui.data.Vertical;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class Label extends UIElement {
    private Component words = Component.empty();
    private final TextStyle style = new TextStyle();

    public Label setText(Component value) {
        words = value;
        return this;
    }

    public Label setText(String value) {
        return setText(Component.literal(value));
    }

    public Component getText() {
        return words;
    }

    public Label textStyle(Consumer<TextStyle> edit) {
        edit.accept(style);
        return this;
    }

    public final class TextStyle {
        private TextWrap wrap = TextWrap.NONE;
        private Horizontal horizontal = Horizontal.LEFT;
        private Vertical vertical = Vertical.CENTER;
        private Integer color;
        private Boolean shadow;
        private boolean adaptiveWidth = true;
        private boolean adaptiveHeight = true;

        public TextStyle textWrap(TextWrap value) {
            wrap = value;
            return this;
        }

        public TextStyle textAlignHorizontal(Horizontal value) {
            horizontal = value;
            return this;
        }

        public TextStyle textAlignVertical(Vertical value) {
            vertical = value;
            return this;
        }

        public TextStyle textColor(int value) {
            color = value;
            return this;
        }

        public TextStyle textShadow(boolean value) {
            shadow = value;
            return this;
        }

        public TextStyle adaptiveWidth(boolean value) {
            adaptiveWidth = value;
            return this;
        }

        public TextStyle adaptiveHeight(boolean value) {
            adaptiveHeight = value;
            return this;
        }
    }

    @Override
    public float intrinsicWidth() {
        return style.adaptiveWidth ? getFont().width(words) : 0;
    }

    private List<FormattedCharSequence> lines(float width) {
        return style.wrap == TextWrap.WRAP && width > 0
            ? getFont().split(words, Math.max(1, (int) width))
            : List.of(words.getVisualOrderText());
    }

    @Override
    public float intrinsicHeight(float width) {
        int count = style.adaptiveHeight ? lines(width).size() : 1;
        return Math.max(12, count * (getFont().lineHeight + 1));
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        float width = getContentWidth();
        float height = getContentHeight();
        if (width <= 0 || height <= 0 || words.getString().isEmpty()) {
            return;
        }
        List<FormattedCharSequence> lines = lines(width);
        int step = getFont().lineHeight + 1;
        float spare = Math.max(0, height - step * lines.size() + 1);
        float y = getContentY() + switch (style.vertical) {
            case TOP -> 0;
            case CENTER -> spare / 2;
            case BOTTOM -> spare;
        };
        int color = style.color == null ? getStyle().textColor() : style.color;
        boolean shadow = style.shadow == null ? getStyle().textShadow() : style.shadow;
        context.enableScissor(getContentX(), getContentY(), width, height);
        for (FormattedCharSequence line : lines) {
            float room = width - getFont().width(line);
            float x = getContentX() + switch (style.horizontal) {
                case LEFT -> 0;
                case CENTER -> Math.max(0, room / 2);
                case RIGHT -> room;
            };
            if (room < 0 && style.wrap == TextWrap.HOVER_ROLL && context.mouseX >= getContentX()
                    && context.mouseX < getContentX() + width && context.mouseY >= getContentY()
                    && context.mouseY < getContentY() + height) {
                x += room * (float) (0.5 - 0.5 * Math.cos(System.currentTimeMillis() / 750.0));
            }
            context.drawText(line, x, y, color, shadow);
            y += step;
        }
        context.disableScissor();
    }
}
