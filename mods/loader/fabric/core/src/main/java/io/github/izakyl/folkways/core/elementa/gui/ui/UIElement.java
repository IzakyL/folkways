package io.github.izakyl.folkways.core.elementa.gui.ui;

import gg.essential.elementa.components.UIContainer;
import gg.essential.elementa.constraints.PixelConstraint;
import io.github.izakyl.folkways.core.elementa.gui.texture.IGuiTexture;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.HoverTooltips;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvent;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEventListener;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.elementa.gui.ui.layout.Layout;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import io.github.izakyl.folkways.core.elementa.gui.ui.style.Style;
import io.github.izakyl.folkways.core.elementa.gui.ui.style.Stylesheet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.Rect2i;
import org.joml.Vector2f;

/** A desk control backed by an Elementa container. All drawing uses logical screen coordinates. */
public class UIElement {
    private static final ClassValue<String> TYPES = new ClassValue<>() {
        @Override
        protected String computeValue(Class<?> type) {
            return type.getSimpleName().replaceAll("([a-z])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
        }
    };

    private final UIContainer component = new UIContainer();
    private final Layout layout = new Layout();
    private final Style style = new Style(this);
    private final List<UIElement> children = new ArrayList<>();
    private final Set<String> classes = new LinkedHashSet<>();
    private final Map<String, List<Listener>> listeners = new HashMap<>();
    private String id = "";
    private UIElement parent;
    private ModularUI ui;
    private UIEvent current;
    private boolean display = true;
    private boolean visible = true;
    private boolean active = true;
    private boolean hitTest = true;
    private float x;
    private float y;
    private float width;
    private float height;
    private float layoutX;
    private float layoutY;

    public UIContainer component() {
        return component;
    }

    public void attach(ModularUI owner) {
        ui = owner;
        for (UIElement child : children) {
            child.attach(owner);
        }
    }

    public ModularUI getModularUI() {
        return ui;
    }

    public UIElement getParent() {
        return parent;
    }

    public List<UIElement> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public List<UIElement> getSafeChildren() {
        return List.copyOf(children);
    }

    public UIElement addChildAt(UIElement child, int index) {
        for (UIElement at = this; at != null; at = at.parent) {
            if (at == child) {
                throw new IllegalArgumentException("A control cannot contain itself");
            }
        }
        if (child.parent != null) {
            child.parent.removeChild(child);
        }
        int slot = Math.min(index, children.size());
        children.add(slot, child);
        component.insertChildAt(child.component, slot);
        child.parent = this;
        child.attach(ui);
        return this;
    }

    public UIElement addChild(UIElement child) {
        return addChildAt(child, children.size());
    }

    public UIElement addChildren(UIElement... elements) {
        for (UIElement child : elements) {
            addChild(child);
        }
        return this;
    }

    public boolean removeChild(UIElement child) {
        if (!children.remove(child)) {
            return false;
        }
        component.removeChild(child.component);
        child.parent = null;
        child.attach(null);
        child.dispatchDirect(new UIEvent(UIEvents.REMOVED, child));
        return true;
    }

    public void clearAllChildren() {
        for (UIElement child : getSafeChildren()) {
            removeChild(child);
        }
    }

    public String getId() {
        return id;
    }

    public UIElement setId(String value) {
        id = value;
        return this;
    }

    public String getType() {
        return TYPES.get(getClass());
    }

    public UIElement addClass(String name) {
        classes.add(name);
        return this;
    }

    public UIElement removeClass(String name) {
        classes.remove(name);
        return this;
    }

    public boolean hasClass(String name) {
        return classes.contains(name);
    }

    public Set<String> getClasses() {
        return Collections.unmodifiableSet(classes);
    }

    public UIElement addLocalStylesheet(Stylesheet sheet) {
        style.add(sheet);
        return this;
    }

    public UIElement style(Consumer<Style> edit) {
        edit.accept(style);
        return this;
    }

    public Style getStyle() {
        return style;
    }

    public UIElement layout(Consumer<Layout> edit) {
        edit.accept(layout);
        return this;
    }

    public Layout getLayout() {
        return layout;
    }

    public UIElement setDisplay(boolean value) {
        display = value;
        return this;
    }

    public boolean isDisplay() {
        return display;
    }

    // Layout reads the local flag through isDisplay(). A descendant can retain its
    // last bounds while a whole row is hidden, so panel queries need the full path.
    public boolean isDisplayed() {
        for (UIElement node = this; node != null; node = node.parent) {
            if (!node.display) {
                return false;
            }
        }
        return true;
    }

    public boolean isVisible() {
        return display && visible && style.opacity() > 0;
    }

    public UIElement setActive(boolean value) {
        active = value;
        return this;
    }

    public boolean isActive() {
        return active;
    }

    public UIElement setOverflowVisible(boolean value) {
        style.overflowVisible(value);
        return this;
    }

    public UIElement setAllowHitTest(boolean value) {
        hitTest = value;
        return this;
    }

    public float intrinsicWidth() {
        return 0;
    }

    public float intrinsicHeight(float availableWidth) {
        return 0;
    }

    public float scrollX() {
        return 0;
    }

    public float scrollY() {
        return 0;
    }

    public void setBounds(float left, float top, float wide, float tall) {
        float localX = parent == null ? left : left - parent.x;
        float localY = parent == null ? top : top - parent.y;
        if (left == x && top == y && width == wide && height == tall
            && localX == layoutX && localY == layoutY) {
            return;
        }
        x = left;
        y = top;
        layoutX = localX;
        layoutY = localY;
        width = wide;
        height = tall;
        component.setX(new PixelConstraint(localX));
        component.setY(new PixelConstraint(localY));
        component.setWidth(new PixelConstraint(wide));
        component.setHeight(new PixelConstraint(tall));
        onLayoutChanged();
    }

    protected void onLayoutChanged() {
        dispatchDirect(new UIEvent(UIEvents.LAYOUT_CHANGED, this));
    }

    public float getPositionX() {
        return x;
    }

    public float getPositionY() {
        return y;
    }

    public float getLayoutX() {
        return layoutX;
    }

    public float getLayoutY() {
        return layoutY;
    }

    public float getSizeWidth() {
        return width;
    }

    public float getSizeHeight() {
        return height;
    }

    public float getContentX() {
        return x + layout.paddingLeft();
    }

    public float getContentY() {
        return y + layout.paddingTop();
    }

    public float getContentWidth() {
        return Math.max(0, width - layout.paddingLeft() - layout.paddingRight());
    }

    public float getContentHeight() {
        return Math.max(0, height - layout.paddingTop() - layout.paddingBottom());
    }

    public Font getFont() {
        return Minecraft.getInstance().font;
    }

    public void focus() {
        if (ui != null) {
            ui.setFocus(this);
        }
    }

    public boolean isFocused() {
        return ui != null && ui.getFocusedElement() == this;
    }

    public boolean isHover() {
        return ui != null && ui.getLastHoveredElement() == this;
    }

    public boolean isSelfOrChildHover() {
        return ui != null && ui.isHovered(this);
    }

    /** Holds its room in the layout either way; {@link #setDisplay} gives it up. */
    public UIElement setVisible(boolean value) {
        visible = value;
        return this;
    }

    public boolean isAncestorOf(UIElement other) {
        for (UIElement node = other == null ? null : other.parent; node != null; node = node.parent) {
            if (node == this) {
                return true;
            }
        }
        return false;
    }

    public static boolean isMouseOverRect(float x, float y, float width, float height, float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public Vector2f getLocalMouse(float mouseX, float mouseY) {
        return new Vector2f(mouseX, mouseY);
    }

    /** Begins a drag from the pointer event being handled; {@code preview} follows the pointer. */
    public UIEvent.DragHandler startDrag(Object payload, IGuiTexture preview) {
        current.dragHandler.draggingObject = payload;
        current.dragHandler.preview = preview;
        return current.dragHandler;
    }

    protected boolean isShiftDown() {
        return current != null && current.isShiftDown();
    }

    private record Listener(UIEventListener callback, boolean capture) {
    }

    public UIElement addEventListener(String type, UIEventListener callback) {
        return addEventListener(type, callback, false);
    }

    public UIElement addEventListener(String type, UIEventListener callback, boolean capture) {
        listeners.computeIfAbsent(type, key -> new ArrayList<>()).add(new Listener(callback, capture));
        return this;
    }

    public void removeEventListener(String type, UIEventListener callback) {
        List<Listener> handlers = listeners.get(type);
        if (handlers != null) {
            handlers.removeIf(listener -> listener.callback == callback);
        }
    }

    private void deliver(UIEvent event, boolean capture) {
        if (!capture && event.type.equals(UIEvents.HOVER_TOOLTIPS) && event.hoverTooltips == null
            && !style.getTooltips().isEmpty()) {
            event.hoverTooltips = HoverTooltips.empty();
            event.hoverTooltips.texts.addAll(style.getTooltips());
        }
        List<Listener> handlers = listeners.get(event.type);
        if (handlers == null) {
            return;
        }
        UIEvent previous = current;
        current = event;
        try {
            for (Listener listener : List.copyOf(handlers)) {
                if (listener.capture == capture) {
                    listener.callback.handleEvent(event);
                }
            }
        } finally {
            current = previous;
        }
    }

    public void dispatchDirect(UIEvent event) {
        deliver(event, true);
        if (!event.stopped) {
            deliver(event, false);
        }
    }

    public void dispatch(UIEvent event) {
        // An action can remove or reparent controls while the event travels along the original path.
        List<UIElement> path = new ArrayList<>();
        for (UIElement node = this; node != null; node = node.parent) {
            path.add(node);
        }
        for (int i = path.size() - 1; i >= 0 && !event.stopped; i--) {
            path.get(i).deliver(event, true);
        }
        for (UIElement node : path) {
            if (event.stopped) {
                break;
            }
            node.deliver(event, false);
        }
    }

    public void tick() {
        if (listeners.containsKey(UIEvents.TICK)) {
            dispatchDirect(new UIEvent(UIEvents.TICK, this));
        }
        for (UIElement child : getSafeChildren()) {
            child.tick();
        }
    }

    private List<UIElement> ordered() {
        if (children.size() < 2) {
            return children;
        }
        List<UIElement> ordered = new ArrayList<>(children);
        ordered.sort(Comparator.comparingInt(child -> child.style.zIndex()));
        return ordered;
    }

    public UIElement hit(float mouseX, float mouseY) {
        if (!isVisible()) {
            return null;
        }
        boolean inside = component.isPointInside(mouseX, mouseY);
        if (!inside && !style.overflowVisible()) {
            return null;
        }
        List<UIElement> ordered = ordered();
        for (int i = ordered.size() - 1; i >= 0; i--) {
            UIElement target = ordered.get(i).hit(mouseX, mouseY);
            if (target != null) {
                return target;
            }
        }
        return inside && hitTest ? this : null;
    }

    public void render(GUIContext context) {
        if (!isVisible()) {
            return;
        }
        boolean clip = !style.overflowVisible();
        if (clip) {
            context.enableScissor(x, y, width, height);
        }
        try {
            drawBackgroundTexture(context);
            drawBackgroundAdditional(context);
            for (UIElement child : ordered()) {
                child.render(context);
            }
            drawBackgroundOverlay(context);
        } finally {
            if (clip) {
                context.disableScissor();
            }
        }
    }

    public void appendExtraAreas(List<Rect2i> areas) {
        for (UIElement child : children) {
            if (child.isVisible()) {
                child.appendExtraAreas(areas);
            }
        }
    }

    public void drawBackgroundTexture(GUIContext context) {
        context.drawTexture(style.background(isSelfOrChildHover(), ui != null && ui.isPressed(this)),
            x, y, width, height);
    }

    public void drawBackgroundOverlay(GUIContext context) {
        context.drawTexture(style.overlay(), x, y, width, height);
    }

    public void drawBackgroundAdditional(GUIContext context) {
    }
}
