package io.github.izakyl.folkways.core.elementa.gui.ui;

import gg.essential.elementa.ElementaVersion;
import gg.essential.elementa.components.Window;
import gg.essential.universal.UKeyboard;
import io.github.izakyl.folkways.core.elementa.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvent;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.elementa.gui.ui.layout.Layout;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Player;

/** A single Elementa window, either full-screen or embedded in the overhead screen. */
public final class ModularUI {
    public final UI ui;
    public final Player player;
    private final Window window = new Window(ElementaVersion.V11);
    private final ModularUIWidget widget = new ModularUIWidget();
    private UIElement focused;
    private UIElement hovered;
    private UIElement pressed;
    private UIElement lastDown;
    private UIEvent press;
    private UIElement lastClick;
    private long lastClickTime;
    private int lastButton;

    public ModularUI(UI ui, Player player) {
        this.ui = ui;
        this.player = player;
        window.addChild(root().component());
        root().attach(this);
    }

    public static ModularUI of(Screen screen) {
        if (screen != null) {
            for (var child : screen.children()) {
                if (child instanceof ModularUIWidget panel) {
                    return panel.getModularUI();
                }
            }
        }
        return null;
    }

    public UIElement root() {
        return ui.getRootElement();
    }

    public ModularUIWidget getWidget() {
        return widget;
    }

    public void setScreenAndInit(Screen screen) {
        widget.setWidth(screen.width);
        widget.setHeight(screen.height);
        arrange();
    }

    private void arrange() {
        Layout.arrange(root(), widget.getWidth(), widget.getHeight());
        window.invalidateCachedConstraints();
    }

    public void onRemoved() {
        clearFocus();
        hovered = null;
        pressed = null;
        press = null;
        lastClick = null;
        lastDown = null;
        root().dispatch(new UIEvent(UIEvents.REMOVED, root()));
    }

    public void tick() {
        root().tick();
        for (UIElement node = focused; node != null; node = node.getParent()) {
            if (!node.isVisible() || node.getModularUI() != this) {
                clearFocus();
                break;
            }
        }
    }

    public UIElement getFocusedElement() {
        return focused;
    }

    public void clearFocus() {
        setFocus(null);
    }

    public void setFocus(UIElement next) {
        if (focused == next) {
            return;
        }
        UIElement previous = focused;
        focused = next;
        window.unfocus();
        if (previous != null) {
            previous.dispatch(new UIEvent(UIEvents.BLUR, previous));
        }
        if (next != null && focused == next) {
            window.focus(next.component());
            next.dispatch(new UIEvent(UIEvents.FOCUS, next));
        }
    }

    public UIElement hitTestAtScreen(double x, double y) {
        return root().hit((float) x, (float) y);
    }

    public UIElement getLastMouseDownElement() {
        return lastDown;
    }

    public UIElement getLastHoveredElement() {
        return hovered;
    }

    public List<UIElement> getLastHoveredElements() {
        List<UIElement> path = new ArrayList<>();
        for (UIElement node = hovered; node != null; node = node.getParent()) {
            path.add(node);
        }
        return path;
    }

    private static boolean contains(UIElement container, UIElement node) {
        for (; node != null; node = node.getParent()) {
            if (node == container) {
                return true;
            }
        }
        return false;
    }

    public boolean isPressed(UIElement node) {
        return contains(node, pressed);
    }

    public boolean isHovered(UIElement node) {
        return contains(node, hovered);
    }

    public void refreshHoveredElementAtScreen(float x, float y) {
        UIElement previous = hovered;
        hovered = hitTestAtScreen(x, y);
        if (previous != hovered) {
            if (previous != null) {
                previous.dispatch(pointer(UIEvents.MOUSE_LEAVE, previous, x, y, -1));
            }
            if (hovered != null) {
                hovered.dispatch(pointer(UIEvents.MOUSE_ENTER, hovered, x, y, -1));
            }
        }
    }

    private UIEvent pointer(String type, UIElement target, double x, double y, int button) {
        UIEvent event = new UIEvent(type, target);
        event.x = (float) x;
        event.y = (float) y;
        event.button = button;
        if (button >= 0 || type.equals(UIEvents.MOUSE_WHEEL)) {
            event.modifiers = (UKeyboard.isShiftKeyDown() ? WidgetBoundary.SHIFT : 0)
                | (UKeyboard.isCtrlKeyDown() ? WidgetBoundary.CONTROL : 0)
                | (UKeyboard.isAltKeyDown() ? WidgetBoundary.ALT : 0);
        }
        if (press != null) {
            event.dragHandler = press.dragHandler;
            event.dragStartX = press.x;
            event.dragStartY = press.y;
        }
        return event;
    }

    public final class ModularUIWidget extends WidgetBoundary {
        public ModularUI getModularUI() {
            return ModularUI.this;
        }

        @Override
        public boolean isMouseOver(double x, double y) {
            return pressed != null || hitTestAtScreen(x, y) != null;
        }

        @Override
        protected void paint(GuiGraphics graphics, int x, int y, float delta) {
            arrange();
            window.prepareFrame();
            refreshHoveredElementAtScreen(x, y);
            GUIContext context = new GUIContext(graphics, x, y, delta);
            root().render(context);
            if (press != null) {
                press.dragHandler.draw(context);
            }
            if (hovered != null && pressed == null) {
                UIEvent event = pointer(UIEvents.HOVER_TOOLTIPS, hovered, x, y, -1);
                hovered.dispatch(event);
                if (event.hoverTooltips != null && !event.hoverTooltips.texts.isEmpty()) {
                    tooltip(graphics, event.hoverTooltips, x, y);
                }
            }
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            refreshHoveredElementAtScreen((float) x, (float) y);
            UIElement target = hovered;
            if (target == null) {
                clearFocus();
                return false;
            }
            window.mouseClick(x, y, button);
            setFocus(target);
            pressed = target;
            lastDown = target;
            press = pointer(UIEvents.MOUSE_DOWN, target, x, y, button);
            target.dispatch(press);
            return true;
        }

        @Override
        public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
            if (pressed == null || button != press.button) {
                return false;
            }
            refreshHoveredElementAtScreen((float) x, (float) y);
            pressed.dispatch(pointer(UIEvents.MOUSE_MOVE, pressed, x, y, button));
            if (pressed != null && press.dragHandler.draggingObject != null) {
                pressed.dispatch(pointer(UIEvents.DRAG_UPDATE, pressed, x, y, button));
                if (pressed != null) {
                    pressed.dispatch(pointer(UIEvents.DRAG_SOURCE_UPDATE, pressed, x, y, button));
                }
            }
            return true;
        }

        @Override
        public boolean mouseReleased(double x, double y, int button) {
            if (pressed == null || button != press.button) {
                return false;
            }
            window.mouseRelease();
            refreshHoveredElementAtScreen((float) x, (float) y);
            UIElement target = pressed;
            boolean dragging = press.dragHandler.draggingObject != null;
            // A press on a title-bar button arms the window drag as well.
            boolean click = !dragging || (Math.abs(press.x - x) < 2 && Math.abs(press.y - y) < 2);
            pressed = null;
            target.dispatch(pointer(UIEvents.MOUSE_UP, target, x, y, button));
            if (dragging) {
                target.dispatch(pointer(UIEvents.DRAG_END, target, x, y, button));
            }
            if (click && target == hovered && target.getModularUI() == ModularUI.this) {
                long now = System.nanoTime();
                boolean twice = target == lastClick && button == lastButton && now - lastClickTime < 250_000_000L;
                lastClickTime = now;
                lastClick = twice ? null : target;
                lastButton = button;
                target.dispatch(pointer(UIEvents.CLICK, target, x, y, button));
                if (twice && target.getModularUI() == ModularUI.this) {
                    target.dispatch(pointer(UIEvents.DOUBLE_CLICK, target, x, y, button));
                }
            }
            press = null;
            return true;
        }

        @Override
        public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            refreshHoveredElementAtScreen((float) x, (float) y);
            if (hovered == null) {
                return false;
            }
            window.mouseScroll(horizontal, vertical);
            UIEvent event = pointer(UIEvents.MOUSE_WHEEL, hovered, x, y, -1);
            event.deltaY = (float) vertical;
            hovered.dispatch(event);
            return true;
        }

        @Override
        public boolean keyPressed(int key, int scanCode, int modifiers) {
            UIElement target = focused == null ? root() : focused;
            UIEvent event = new UIEvent(UIEvents.KEY_DOWN, target);
            event.keyCode = key;
            event.modifiers = modifiers;
            window.keyType((char) 0, key);
            target.dispatch(event);
            return event.stopped;
        }

        @Override
        public boolean charTyped(char character, int modifiers) {
            if (focused == null) {
                return false;
            }
            UIEvent event = new UIEvent(UIEvents.CHAR_TYPED, focused);
            event.codePoint = character;
            event.modifiers = modifiers;
            window.keyType(character, 0);
            focused.dispatch(event);
            return event.stopped || focused instanceof TextField;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
