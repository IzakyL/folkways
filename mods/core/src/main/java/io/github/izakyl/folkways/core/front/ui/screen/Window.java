package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.gui.util.WindowDragHelper;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.front.api.ui.Plates;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.api.ui.Veil;
import io.github.izakyl.folkways.core.front.client.IconTooltips;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector2f;

public final class Window implements Pane {

    static final float TITLE_HEIGHT = 22f;

    private static final float RESIZE_BORDER = 3f;

    private static final float CLOSE_SIZE = 18f;

    private static final float BESIDE_GAP = 6f;

    private static final int EDGE = 0xFF6F7F7A;

    private static int raising = 1;

    private final String id;
    private final WindowGeometry.Box byDefault;
    private final float minWidth;
    private final float minHeight;

    private final UIElement frame = new UIElement();
    private final UIElement titleBar = new UIElement();
    private final UIElement body = new UIElement();
    private final Label caption = new Label();
    private final Button closeButton = new Button();
    private final List<UIElement> placed = new ArrayList<>();

    private Runnable onClose = () -> {
    };
    private Runnable dismissed = () -> {
    };
    private boolean open;
    private boolean passing;
    private int order;
    private boolean centring = true;
    private boolean automaticPosition = true;
    private float lastDeskWidth;
    private float lastDeskHeight;
    private float preferredWidth;
    private float preferredHeight;
    private float wantedWidth;
    private float wantedHeight;
    private WindowGeometry.Box pressedAt;
    private Window beside;
    private boolean staggerBeside;
    private IGuiTexture dressedPlate;
    private boolean overlapping;
    private boolean covered;

    private Window(String id, Component title, WindowGeometry.Box byDefault,
            float minWidth, float minHeight) {
        this.id = id;
        this.byDefault = byDefault;
        this.minWidth = minWidth;
        this.minHeight = minHeight;
        preferredWidth = byDefault.width();
        preferredHeight = byDefault.height();
        wantedWidth = preferredWidth;
        wantedHeight = preferredHeight;

        caption.setText(title);
        caption.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        caption.textStyle(style -> style.textWrap(TextWrap.HIDE));

        closeButton.setText(Component.literal("×"));
        closeButton.addClass("folkways_chrome");
        closeButton.layout(layout ->
            layout.width(CLOSE_SIZE).height(CLOSE_SIZE).flexShrink(0).paddingAll(0));
        closeButton.setOnClick(event -> {
            close();
            dismissed.run();
        });
        closeButton.style(style -> style.tooltips(Component.translatable("folkways.ui.close")));
        Tokens.name(closeButton, "folkways.window.close." + id);

        titleBar.layout(layout -> layout.flexDirection(FlexDirection.ROW)
            .paddingHorizontal(4).height(TITLE_HEIGHT).alignItems(AlignItems.CENTER).gapAll(Rows.GAP).flexShrink(0));
        titleBar.setOverflowVisible(false);
        titleBar.addChildren(caption, closeButton);
        titleBar.addClass("__dialog_title__");

        body.layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
            .flexGrow(1).flexShrink(1).minHeight(0).gapAll(5));
        body.setOverflowVisible(false);

        frame.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE)
            .flexDirection(FlexDirection.COLUMN)
            .left(byDefault.x()).top(byDefault.y())
            .width(byDefault.width()).height(byDefault.height()));
        frame.addClass("panel_bg");
        frame.addClass(PLATE);
        frame.style(style -> style.background(plateTexture(plateOpacity())));
        frame.setOverflowVisible(false);
        frame.addChildren(titleBar, body);
        frame.setDisplay(false);
        Tokens.name(frame, "folkways.window." + id);

        // On the way down to whatever was pressed: a press that opens another window must find this one
        // already raised, or the new window opens underneath it.
        frame.addEventListener(UIEvents.MOUSE_DOWN, event -> raise(), true);
        if (LDLib2.isRemote()) {
            draggable();
        }
    }

    public static Window of(String id, Component title, float x, float y, float width, float height,
            float minWidth, float minHeight) {
        return new Window(id, title, new WindowGeometry.Box(x, y, width, height),
            minWidth, minHeight);
    }

    @Override
    public void titleAction(UIElement action) {
        titleBar.removeChild(closeButton);
        titleBar.addChildren(action, closeButton);
    }

    /** Puts these in the title bar beside the close button in place of whatever was there, for a host that changes. */
    public void titleActions(List<UIElement> actions) {
        placed.forEach(titleBar::removeChild);
        placed.clear();
        actions.forEach(this::titleAction);
        placed.addAll(actions);
    }

    @Override
    public void offsetCloseTooltip() {
        if (LDLib2.isRemote()) {
            IconTooltips.install(closeButton,
                Component.translatable("folkways.ui.close"));
        }
    }

    @Override
    public void dress(String styleClass, ResourceLocation stylesheet, IGuiTexture background) {
        dressedPlate = background;
        frame.addClass(styleClass);
        frame.style(style -> style.background(overlapping ? plateTexture(1.0F) : background));
        if (LDLib2.isRemote()) {
            frame.addLocalStylesheet(StylesheetManager.INSTANCE.getStylesheetSafe(stylesheet));
        }
    }

    /** How tall a compact window's title bar is, and its close button. */
    public static final float COMPACT_TITLE_HEIGHT = 12f;
    /**
     * How much of a compact window's height is not its body: the slim title bar, the plate's padding about it and the
     * body ({@link Plates#PAD_X}, the stylesheet's {@code panel_bg} padding), and the gap between them.
     */
    public static final float COMPACT_CHROME = COMPACT_TITLE_HEIGHT + 2 * Plates.PAD_X + 2;
    private static final float COMPACT_CLOSE_SIZE = 11f;
    private static final float COMPACT_TITLE_PADDING = 1f;

    /** The compact title bar with just its caption and close button, before the frame's padding. */
    public static float compactTitleWidth(Component title) {
        return compactTitleWidth(title, 0);
    }

    /** The compact title bar with its caption, this many small actions (as the dock's pin) and its close button. */
    public static float compactTitleWidth(Component title, int actions) {
        return Minecraft.getInstance().font.width(title) + 2 * COMPACT_TITLE_PADDING
            + (actions + 1) * (Rows.GAP + COMPACT_CLOSE_SIZE);
    }

    /**
     * Gives the window a slim title bar, as a card standing small in the world has, or the usual one back: its title
     * in a line of its own and a small close button, the body close under it.
     */
    public void compactTitle(boolean compact) {
        float height = compact ? COMPACT_TITLE_HEIGHT : TITLE_HEIGHT;
        float close = compact ? COMPACT_CLOSE_SIZE : CLOSE_SIZE;
        titleBar.layout(layout -> layout.height(height).paddingHorizontal(compact ? COMPACT_TITLE_PADDING : 4));
        closeButton.layout(layout -> layout.width(close).height(close));
        body.layout(layout -> layout.gapAll(compact ? 2 : 5));
    }

    /** A control menu closes from its world marker or Escape. Use the caption's end for its status. */
    public void menuTitle(UIElement status) {
        compactTitle(true);
        titleBar.removeChild(closeButton);
        titleBar.addChildren(status);
    }

    public void titleTooltip(List<Component> lines) {
        caption.style(style -> style.tooltips(lines.toArray(Component[]::new)));
    }

    /** Style class of a window's frame, the dark see-through plate the world's own cards stand on. */
    public static final String PLATE = "folkways_plate";

    /**
     * How much of the world a plate hides: the player's text background opacity where they set one, never so little
     * that bright ground washes out its words ({@link Plates}).
     */
    public static float plateOpacity() {
        return LDLib2.isRemote() ? Plates.opacity() : Plates.OPACITY;
    }

    private static IGuiTexture plateTexture(float opacity) {
        return new ColorRectTexture(Plates.color(opacity));
    }

    /** Sets how much of the world the window's plate hides, as the world's cards beside it do. */
    public void plate(float opacity) {
        frame.style(style -> style.background(plateTexture(opacity)));
    }

    /**
     * Has the window stand out from those it lies over, by a line around it, and stand back from those over it, by
     * fading what it shows. Its plate stays whole: words of one window seen through another would read as neither.
     */
    void stacked(boolean over, boolean under) {
        if (over != overlapping || under != covered) {
            covered = under;
            frame.style(style -> style.overlay(over || under ? new Veil(under, over ? EDGE : 0) : IGuiTexture.EMPTY));
        }
        overlapping(over);
    }

    private void overlapping(boolean value) {
        if (overlapping == value) {
            return;
        }
        overlapping = value;
        if (!value && dressedPlate != null) {
            frame.style(style -> style.background(dressedPlate));
        } else {
            plate(value ? 1.0F : plateOpacity());
        }
    }

    private void draggable() {
        WindowDragHelper.setDragMove(titleBar, frame, event -> pressed(), event -> moved());
        WindowDragHelper.setBorderResize(frame, frame, RESIZE_BORDER,
            new Vector2f(minWidth, minHeight), new Vector2f(Float.MAX_VALUE, Float.MAX_VALUE),
            event -> pressed(), (event, handle) -> true, event -> moved());
        titleBar.addEventListener(UIEvents.DOUBLE_CLICK, event -> {
            WindowGeometry.forget(id);
            automaticPosition = true;
            centring = true;
        });
    }

    // A press on the title bar's own controls, the menu or the colony's name, also starts a drag that ends where it
    // began. Only a drag that moved or sized the window is remembered: remembering a click would pin a window that
    // a small screen had squeezed at that squeezed size, and it would not grow back when the screen did.
    private boolean pressed() {
        pressedAt = boxNow();
        return true;
    }

    private void moved() {
        if (!boxNow().equals(pressedAt)) {
            remember();
        }
    }

    private WindowGeometry.Box boxNow() {
        return new WindowGeometry.Box(frame.getLayoutX(), frame.getLayoutY(), frame.getSizeWidth(), frame.getSizeHeight());
    }

    private void remember() {
        if (!open || frame.getSizeWidth() <= 0f || frame.getSizeHeight() <= 0f) {
            return;
        }
        automaticPosition = false;
        centring = false;
        wantedWidth = frame.getSizeWidth();
        wantedHeight = frame.getSizeHeight();
        if (passing) {
            return;
        }
        WindowGeometry.put(id, new WindowGeometry.Box(
            frame.getLayoutX(), frame.getLayoutY(), frame.getSizeWidth(), frame.getSizeHeight()));
    }

    private void apply(WindowGeometry.Box box) {
        wantedWidth = Math.max(minWidth, box.width());
        wantedHeight = Math.max(minHeight, box.height());
        frame.layout(layout -> layout.left(box.x()).top(box.y())
            .width(wantedWidth).height(wantedHeight));
    }

    void clampInto(float deskWidth, float deskHeight) {
        if (!open || deskWidth <= 0f || deskHeight <= 0f) {
            return;
        }
        if (automaticPosition && (deskWidth != lastDeskWidth || deskHeight != lastDeskHeight)) {
            centring = true;
        }
        lastDeskWidth = deskWidth;
        lastDeskHeight = deskHeight;
        if (centring) {
            centring = false;
            apply(spotIn(deskWidth, deskHeight));
            wantedWidth = preferredWidth;
            wantedHeight = preferredHeight;
            return;
        }
        if (frame.getSizeWidth() <= 0f || frame.getSizeHeight() <= 0f) {
            return;
        }
        float width = Math.min(wantedWidth, deskWidth);
        float height = Math.min(wantedHeight, deskHeight);
        float x = Math.max(0f, Math.min(frame.getLayoutX(), deskWidth - width));
        float y = Math.max(0f, Math.min(frame.getLayoutY(), deskHeight - height));
        if (x == frame.getLayoutX() && y == frame.getLayoutY()
            && width == frame.getSizeWidth() && height == frame.getSizeHeight()) {
            return;
        }
        frame.layout(layout -> layout.left(x).top(y).width(width).height(height));
    }

    // A page may need more room than a compact list. Keep a user's remembered size and position.
    public void preferSize(float width, float height) {
        if (preferredWidth == width && preferredHeight == height) return;
        preferredWidth = Math.max(minWidth, width);
        preferredHeight = Math.max(minHeight, height);
        if (automaticPosition) {
            centring = true;
            settle();
        }
    }

    void resetLayout() {
        automaticPosition = true;
        centring = true;
        wantedWidth = preferredWidth;
        wantedHeight = preferredHeight;
        settle();
    }

    void nextTo(Window neighbour) {
        beside = neighbour == this ? null : neighbour;
    }

    @Override
    public void beside(Pane pane) {
        if (pane instanceof Window window) {
            nextTo(window);
            staggerBeside = true;
        }
    }

    private WindowGeometry.Box spotIn(float deskWidth, float deskHeight) {
        float width = Math.min(preferredWidth, deskWidth);
        float height = Math.min(preferredHeight, deskHeight);
        WindowGeometry.Box middle = new WindowGeometry.Box(
            Math.max(0f, (deskWidth - width) / 2f),
            Math.max(0f, (deskHeight - height) / 2f), width, height);
        if (beside == null || !beside.open || beside.frame.getSizeWidth() <= 0f) {
            return middle;
        }
        float hostLeft = beside.frame.getLayoutX();
        float hostRight = hostLeft + beside.frame.getSizeWidth();
        float top = Math.max(0f, Math.min(deskHeight - height, beside.frame.getLayoutY()));
        float[][] spots = {
            {hostLeft - BESIDE_GAP - width, top},
            {hostRight + BESIDE_GAP, top},
            {hostLeft, beside.frame.getLayoutY() - BESIDE_GAP - height},
            {hostLeft, beside.frame.getLayoutY() + beside.frame.getSizeHeight() + BESIDE_GAP}
        };
        for (int index = 0; index < spots.length; index++) {
            if (!staggerBeside && index >= 2) {
                break;
            }
            float[] spot = spots[index];
            WindowGeometry.Box candidate = new WindowGeometry.Box(spot[0], spot[1], width, height);
            if (spot[0] >= 0 && spot[1] >= 0 && spot[0] + width <= deskWidth && spot[1] + height <= deskHeight
                && (!staggerBeside || Desk.available(frame.getParent(), this, candidate))) {
                return candidate;
            }
        }
        if (staggerBeside) {
            float x = Math.max(0f, Math.min(deskWidth - width, hostLeft + 120));
            float y = Math.max(0f, Math.min(deskHeight - height, beside.frame.getLayoutY() + TITLE_HEIGHT + 4));
            return new WindowGeometry.Box(x, y, width, height);
        }
        return middle;
    }

    @Override
    public void open() {
        if (open) {
            raise();
            return;
        }
        open = true;
        if (LDLib2.isRemote()) {
            WindowGeometry.Box remembered = WindowGeometry.of(id, byDefault);
            centring = remembered == byDefault;
            automaticPosition = centring;
            apply(remembered);
        }
        frame.setDisplay(true);
        settle();
        raise();
    }

    private void settle() {
        UIElement desk = frame.getParent();
        if (centring && desk != null) {
            clampInto(desk.getSizeWidth(), Math.max(0f, desk.getSizeHeight() - Rows.FOOT));
        }
    }

    @Override
    public void close() {
        if (!open) {
            return;
        }
        open = false;
        frame.setDisplay(false);
        if (LDLib2.isRemote()) {
            WindowGeometry.flush();
        }
        onClose.run();
        if (LDLib2.isRemote() && frame.getParent() != null) {
            Desk.windowClosed(frame.getParent());
        }
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    public void raise() {
        order = raising++;
        int drawn = order;
        frame.style(style -> style.zIndex(drawn));
        if (LDLib2.isRemote() && frame.getParent() != null) {
            Desk.raiseLaunchers(frame.getParent());
            Desk.refreshPlates(frame.getParent());
        }
    }

    int order() {
        return order;
    }

    public static int aboveWindows() {
        return raising;
    }

    @Override
    public void title(Component text) {
        caption.setText(text);
    }

    // A control in the caption's place, at the left of the title bar; the rest of the bar still drags the window.
    public Window lead(UIElement control) {
        UIElement rest = new UIElement().layout(layout -> layout.heightPercent(100)
            .flexGrow(1).flexShrink(1).minWidth(0));
        titleBar.clearAllChildren();
        titleBar.addChildren(control, rest, closeButton);
        return this;
    }

    @Override
    public void onClose(Runnable closed) {
        onClose = closed;
    }

    public Window setOnClose(Runnable closed) {
        onClose = closed;
        return this;
    }

    /** Has the close button do this in place of closing, for a window that may have something to ask first. */
    void closing(Runnable asked) {
        closeButton.setOnClick(event -> asked.run());
    }

    /** For a window on one thing among many: where the player leaves it is not remembered. */
    Window passing() {
        passing = true;
        return this;
    }

    @Override
    public void onDismiss(Runnable both) {
        dismissed = both;
        closeButton.setOnServerClick(event -> both.run());
    }

    public UIElement frame() {
        return frame;
    }

    public UIElement body() {
        return body;
    }

    public String id() {
        return id;
    }
}
