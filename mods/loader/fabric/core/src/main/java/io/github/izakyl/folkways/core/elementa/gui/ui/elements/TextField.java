package io.github.izakyl.folkways.core.elementa.gui.ui.elements;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvent;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import io.github.izakyl.folkways.core.elementa.gui.util.DrawerHelper;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class TextField extends UIElement {
    private final FieldStyle style = new FieldStyle();
    private String raw = "";
    private int anchor;
    private int cursor;
    private float scroll;
    private Consumer<String> responder;
    private Function<String, Component> formatter = Component::literal;
    private Pattern pattern;
    private Range numbers;
    private String lastValid;
    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();

    private record Edit(String text, int start, int end) {
    }

    private record Range(double min, double max, boolean whole) {
        boolean valid(String text) {
            try {
                double value = whole ? Integer.parseInt(text) : Double.parseDouble(text);
                return value >= min && value <= max;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }

        String adjusted(String text, double increment) {
            double start = valid(text) ? Double.parseDouble(text) : min;
            double value = Math.max(min, Math.min(max, start + increment));
            return whole ? Integer.toString((int) value) : Double.toString(value);
        }
    }

    public TextField() {
        layout(box -> box.height(14).paddingHorizontal(3).paddingVertical(2));
        setOverflowVisible(false);
        addEventListener(UIEvents.MOUSE_DOWN, this::onMouseDown);
        addEventListener(UIEvents.DRAG_UPDATE, this::onDragSource);
        addEventListener(UIEvents.MOUSE_WHEEL, this::onMouseWheel);
        addEventListener(UIEvents.KEY_DOWN, this::onKeyDown);
        // A number can be temporarily empty during editing. A subsequent button click
        // must always see a parseable value, including when the field lost focus.
        addEventListener(UIEvents.BLUR, event -> {
            if (isError()) {
                setText(lastValid, false);
            }
        });
        addEventListener(UIEvents.CHAR_TYPED, event -> {
            if (isEditable() && Character.isValidCodePoint(event.codePoint) && !Character.isISOControl(event.codePoint)) {
                insertText(Character.toString(event.codePoint));
                event.stopPropagation();
            }
        });
    }

    public final class FieldStyle {
        private Component placeholder = Component.empty();

        public FieldStyle placeholder(Component value) {
            placeholder = value;
            return this;
        }

        public Component placeholder() {
            return placeholder;
        }

        public ResourceLocation font() {
            return PlatformIds.vanilla("default");
        }

        public float fontSize() {
            return 9;
        }

        public int cursorColor() {
            return 0xffffffff;
        }

        public int textColor() {
            return getStyle().textColor();
        }

        public int errorColor() {
            return 0xffff8f7a;
        }

        public boolean textShadow() {
            return getStyle().textShadow();
        }
    }

    public FieldStyle getTextFieldStyle() {
        return style;
    }

    public TextField textFieldStyle(Consumer<FieldStyle> edit) {
        edit.accept(style);
        return this;
    }

    public TextField setFormatter(Function<String, Component> value) {
        formatter = value;
        return this;
    }

    public Function<String, Component> getFormatter() {
        return formatter;
    }

    public TextField setTextResponder(Consumer<String> handler) {
        responder = handler;
        return this;
    }

    public TextField setTextRegexValidator(String regex) {
        pattern = Pattern.compile(regex);
        return this;
    }

    public TextField setNumbersOnlyInt(int min, int max) {
        numbers = new Range(min, max, true);
        lastValid = numbers.valid(raw) ? raw : Integer.toString(min);
        return setTextRegexValidator("-?[0-9]*");
    }

    public TextField setNumbersOnlyDouble(double min, double max) {
        numbers = new Range(min, max, false);
        lastValid = numbers.valid(raw) ? raw : Double.toString(min);
        return setTextRegexValidator("-?[0-9]*[.]?[0-9]*");
    }

    public boolean isError() {
        return numbers != null && !numbers.valid(raw);
    }

    public boolean isEditable() {
        return isActive();
    }

    public String getValue() {
        return raw;
    }

    public String getRawText() {
        return raw;
    }

    public String getText() {
        return raw;
    }

    public TextField setText(String value) {
        return setText(value, true);
    }

    public TextField setValue(String value) {
        return setText(value);
    }

    public TextField setValue(String value, boolean notify) {
        return setText(value, notify);
    }

    public TextField setText(String value, boolean notify) {
        if (!raw.equals(value)) {
            undo.clear();
            redo.clear();
            update(new Edit(value, value.length(), value.length()), notify);
        }
        return this;
    }

    private void update(Edit edit, boolean notify) {
        raw = edit.text();
        setSelection(edit.start(), edit.end());
        onRawTextUpdate();
        if (isError()) {
            return;
        }
        if (numbers != null) {
            lastValid = raw;
        }
        if (notify && responder != null) {
            responder.accept(raw);
        }
    }

    protected void onRawTextUpdate() {
        scroll = 0;
    }

    public int getCursorPos() {
        return cursor;
    }

    public int getSelectionStart() {
        return anchor;
    }

    public int getSelectionEnd() {
        return cursor;
    }

    public void setCursor(int at) {
        setSelection(at, at);
    }

    public void setSelection(int start, int end) {
        anchor = Math.max(0, Math.min(raw.length(), start));
        cursor = Math.max(0, Math.min(raw.length(), end));
    }

    private void history(Deque<Edit> from, Deque<Edit> to) {
        if (!from.isEmpty()) {
            to.push(new Edit(raw, anchor, cursor));
            update(from.pop(), true);
        }
    }

    public void insertText(String text) {
        int left = Math.min(anchor, cursor);
        String next = raw.substring(0, left) + text + raw.substring(Math.max(anchor, cursor));
        if (next.equals(raw) || next.length() > 32767 || pattern != null && !pattern.matcher(next).matches()) {
            return;
        }
        undo.push(new Edit(raw, anchor, cursor));
        if (undo.size() > 64) {
            undo.removeLast();
        }
        redo.clear();
        update(new Edit(next, left + text.length(), left + text.length()), true);
    }

    private int adjacent(boolean forward) {
        if (forward ? cursor == raw.length() : cursor == 0) {
            return cursor;
        }
        return raw.offsetByCodePoints(cursor, forward ? 1 : -1);
    }

    protected void onKeyDown(UIEvent event) {
        if (!isEditable()) {
            return;
        }
        int key = event.keyCode;
        if (event.isCtrlDown()) {
            var keyboard = Minecraft.getInstance().keyboardHandler;
            switch (key) {
                case InputConstants.KEY_A -> setSelection(0, raw.length());
                case InputConstants.KEY_C, InputConstants.KEY_X -> {
                    keyboard.setClipboard(raw.substring(Math.min(anchor, cursor), Math.max(anchor, cursor)));
                    if (key == InputConstants.KEY_X) {
                        insertText("");
                    }
                }
                case InputConstants.KEY_V -> insertText(keyboard.getClipboard());
                case InputConstants.KEY_Z -> history(undo, redo);
                case InputConstants.KEY_Y -> history(redo, undo);
                default -> {
                    return;
                }
            }
        } else if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
            if (cursor == anchor) {
                anchor = adjacent(key == InputConstants.KEY_DELETE);
            }
            insertText("");
        } else {
            int next = switch (key) {
                case InputConstants.KEY_LEFT -> adjacent(false);
                case InputConstants.KEY_RIGHT -> adjacent(true);
                case InputConstants.KEY_HOME -> 0;
                case InputConstants.KEY_END -> raw.length();
                default -> -1;
            };
            if (next < 0) {
                return;
            }
            setSelection(event.isShiftDown() ? anchor : next, next);
        }
        event.stopPropagation();
    }

    protected void onMouseWheel(UIEvent event) {
        if (numbers != null && isEditable() && event.deltaY != 0) {
            setText(numbers.adjusted(raw, Math.signum(event.deltaY)));
            event.stopPropagation();
        }
    }

    private int width(int end) {
        return getFont().width(formatter.apply(raw.substring(0, end)));
    }

    private int at(float mouseX) {
        float x = mouseX + scroll - getContentX();
        int index = 0;
        while (index < raw.length()) {
            int next = raw.offsetByCodePoints(index, 1);
            if (x < (width(next) + width(index)) / 2f) {
                break;
            }
            index = next;
        }
        return index;
    }

    protected void onMouseDown(UIEvent event) {
        if (event.button == 0) {
            int end = at(event.x);
            setSelection(event.isShiftDown() ? anchor : end, end);
            startDrag(anchor, null);
        }
    }

    protected void onDragSource(UIEvent event) {
        if (event.dragHandler.draggingObject instanceof Integer start) {
            setSelection(start, at(event.x));
        }
    }

    @Override
    public float intrinsicWidth() {
        return 60;
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        float x = getContentX();
        float y = getContentY() + (getContentHeight() - getFont().lineHeight) / 2;
        int caret = width(cursor);
        scroll = Math.max(0, Math.max(caret - getContentWidth() + 1, Math.min(scroll, caret)));
        context.enableScissor(x, getContentY(), getContentWidth(), getContentHeight());
        if (isFocused() && cursor != anchor) {
            int start = width(anchor);
            DrawerHelper.drawSolidRect(context.graphics, x + Math.min(start, caret) - scroll, y,
                Math.abs(start - caret), getFont().lineHeight, 0x906ba88a);
        }
        if (raw.isEmpty()) {
            context.drawText(style.placeholder(), x, y, 0xffa9afa9, false);
        } else {
            context.drawText(formatter.apply(raw), x - scroll, y,
                isError() ? style.errorColor() : style.textColor(), style.textShadow());
        }
        if (isFocused() && System.currentTimeMillis() % 1000 < 500) {
            DrawerHelper.drawSolidRect(context.graphics, x + caret - scroll, y, 1, getFont().lineHeight, style.cursorColor());
        }
        context.disableScissor();
    }
}
