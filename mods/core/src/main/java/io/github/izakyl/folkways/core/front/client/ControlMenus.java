package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.client.CardLines;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Vector2f;

/**
 * The menus of control mode from above, each opened from a facility's mark ({@link ControlMarks}) and standing beside
 * it as a menu stands beside the pointer that opened it: its title, what its card says, then its controls, one to a
 * line. A menu stays open until it is closed, by its close button, by a click on its mark again or by Escape (the one
 * worked last); several stand open at once. A menu opened where it would cover another, or be covered by it, closes
 * that one. Menus follow their marks as the camera moves, and hide while their mark is off the screen, where the mark
 * is kept at the edge. Leaving control mode, or the view, puts them all away, as the dock puts away what it showed.
 *
 * <p>What a menu holds beyond the card's words comes from the {@link Provider} the command view installs, which also
 * says which facilities have controls at all. The menus stand on the dock's desk, whose widget takes the presses and
 * keys that land on them.
 */
public final class ControlMenus {
    static final String ID = "folkways_menu";
    private static final String KEY = "folkways.menu.";
    /** How far a menu stands from its mark, sideways and up, in GUI pixels. */
    private static final float BESIDE = 9;
    private static final float RAISE = 7;
    private static final float EDGE = 2;
    /** The slim title bar, the plate's padding about it and the body, and the gap between them. */
    private static final float TITLE_AND_PLATE = Window.COMPACT_TITLE_HEIGHT + 8 + 2;
    private static final float LINE_HEIGHT = 10;
    private static final float NARROWEST = 110;
    private static final float WIDEST = 240;
    /** A menu's most of the screen's height; its body scrolls past it. */
    private static final float TALLEST = 0.6F;
    /** What the tool holds this near the bottom, as the squad strip, a menu keeps above. */
    private static final int BOTTOM_HELD = 48;
    /** How far apart two menus must stand not to be taken as overlapping, in GUI pixels. */
    private static final int APART = 2;

    /** What a facility's menu holds under its card's words, drawn once and kept up to date by itself. */
    public interface Content {
        Component title();

        UIElement body();

        /** How wide it would like the menu to be, frame included. */
        float width();

        /** How tall its body would like to be. */
        float height();

        /** Every client tick while the menu is open. */
        default void tick() {
        }

        /** False once there is nothing left to show, which closes the menu unless its card still says something. */
        default boolean alive() {
            return true;
        }

        /** The menu was closed. */
        default void closed() {
        }

        /** Presses the control a hotkey names; false when it has none. */
        default boolean press(String token) {
            return false;
        }
    }

    /** What the command view puts into the menus. */
    public interface Provider {
        /** The controls of a facility's menu; empty for one that only tells. */
        Optional<Content> menu(UUID facility);

        /** Whether a facility has controls to work from its menu. */
        boolean controls(UUID facility);
    }

    /** A menu as the last frame laid it, for what checks them. */
    public record Shown(UUID id, String title, boolean displayed, float left, float top, float right, float bottom) {
    }

    private static final class Menu {
        final UUID id;
        final Window window;
        final UIElement lines = new UIElement();
        final Optional<Content> content;
        List<Line> said = List.of();
        Side side = Side.ABOVE;
        ScreenRectangle laid;
        int key = -1;

        Menu(UUID id, Window window, Optional<Content> content) {
            this.id = id;
            this.window = window;
            this.content = content;
        }
    }

    /**
     * Which side of its mark a menu stands on, in the order they are preferred: over it first, as a card stands over
     * what it is of, which leaves the facility and the ground about it in sight to be picked as targets.
     */
    private enum Side { ABOVE, RIGHT, LEFT, BELOW }

    private static Provider provider = new Provider() {
        @Override
        public Optional<Content> menu(UUID facility) {
            return Optional.empty();
        }

        @Override
        public boolean controls(UUID facility) {
            return false;
        }
    };
    private static final Map<UUID, Menu> OPEN = new LinkedHashMap<>();
    /** The desk the open menus stand on; a new one, when the view is opened again, has none of them. */
    private static UIElement desk;
    private static boolean closing;

    private ControlMenus() {
    }

    public static void provider(Provider installed) {
        provider = Objects.requireNonNull(installed);
    }

    static boolean controls(UUID facility) {
        return provider.controls(facility);
    }

    /**
     * Where a picker a menu asks for opens: the whole view, rather than the small menu. The menus stand on the same
     * desk as the dock, so the dock's widget takes the presses and keys that land on them.
     */
    public static Optional<UIElement> desk() {
        return Optional.ofNullable(CardDock.DOCK.desk());
    }

    // ------------------------------------------------------------------------------------------- what is open

    /** The facilities whose menus are open, the one worked last at the end. */
    public static List<UUID> opened() {
        return List.copyOf(OPEN.keySet());
    }

    /** The menu worked last, which Escape closes and hotkeys press. */
    public static Optional<UUID> active() {
        UUID last = null;
        for (UUID id : OPEN.keySet()) {
            last = id;
        }
        return Optional.ofNullable(last);
    }

    public static boolean isOpen(UUID facility) {
        return OPEN.containsKey(facility);
    }

    /** Opens a menu, or closes it when it is open. */
    public static void toggle(UUID facility) {
        if (OPEN.containsKey(facility)) {
            close(facility);
        } else {
            open(facility);
        }
    }

    /**
     * Opens a facility's menu beside its mark, or brings it forward when it is open, closing the menus it would
     * overlap. False when the view from above is not open in control mode, or the facility has nothing to show.
     */
    public static boolean open(UUID facility) {
        UIElement on = CardDock.DOCK.desk();
        if (on == null || !Overhead.activeScreen() || !ColonyHighlightState.controlling()) {
            return false;
        }
        if (on != desk) {
            closeAll();
            desk = on;
        }
        Menu open = OPEN.get(facility);
        if (open != null) {
            forward(open);
            return true;
        }
        Optional<Content> content = provider.menu(facility);
        List<Line> said = ColonyHighlightState.controlLines(facility);
        if (content.isEmpty() && said.isEmpty()) {
            return false;
        }
        Window window = Window.of(ID, title(content, said), 0, 0, NARROWEST, 60, 60, 24);
        window.compactTitle(true);
        Menu menu = new Menu(facility, window, content);
        menu.lines.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100).gapAll(1)
            .paddingHorizontal(2).flexShrink(0));
        Tokens.name(menu.lines, KEY + "lines");
        UIElement page = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
            .widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0).gapAll(3));
        page.addChildren(menu.lines);
        content.ifPresent(holds -> page.addChildren(holds.body()));
        window.body().addChildren(page);
        window.setOnClose(() -> {
            if (!closing) {
                forget(menu);
            }
        });
        // A press anywhere on a menu makes it the one worked last.
        window.frame().addEventListener(UIEvents.MOUSE_DOWN, event -> forward(menu), true);
        desk.addChildren(window.frame());
        lines(menu, said);
        // Beside the mark on the side that covers no other menu and the fewest other marks; where every side would
        // cover a menu, on the best of them, closing the menus it covers.
        Optional<Vector2f> mark = ControlMarks.where(facility);
        if (mark.isPresent()) {
            Map<UUID, Vector2f> marks = ControlMarks.onScreen();
            int best = Integer.MAX_VALUE;
            ScreenRectangle at = null;
            for (Side side : Side.values()) {
                ScreenRectangle placed = place(menu, mark.get(), side);
                int cost = 0;
                for (Menu other : OPEN.values()) {
                    if (other.laid != null && (meet(placed, other.laid) || covers(placed, marks.get(other.id)))) {
                        cost += 1000;
                    }
                }
                for (Map.Entry<UUID, Vector2f> other : marks.entrySet()) {
                    if (covers(placed, other.getValue())) {
                        // A mark under a menu cannot be clicked: covering a few costs more than closing a menu.
                        cost += other.getKey().equals(facility) ? 5000 : OPEN.containsKey(other.getKey()) ? 0 : 300;
                    }
                }
                cost += side.ordinal();
                if (cost < best) {
                    best = cost;
                    at = placed;
                    menu.side = side;
                }
            }
            for (Menu other : List.copyOf(OPEN.values())) {
                if (other.laid != null && (meet(at, other.laid) || covers(at, marks.get(other.id)))) {
                    close(other.id);
                }
            }
        }
        OPEN.put(facility, menu);
        window.open();
        window.frame().setDisplay(false);
        return true;
    }

    public static void close(UUID facility) {
        Menu menu = OPEN.get(facility);
        if (menu == null) {
            return;
        }
        closing = true;
        menu.window.close();
        closing = false;
        forget(menu);
    }

    static void closeAll() {
        List.copyOf(OPEN.keySet()).forEach(ControlMenus::close);
    }

    private static void forget(Menu menu) {
        if (OPEN.remove(menu.id) == null) {
            return;
        }
        if (menu.window.frame().getParent() != null) {
            menu.window.frame().getParent().removeChild(menu.window.frame());
        }
        menu.content.ifPresent(Content::closed);
    }

    private static void forward(Menu menu) {
        if (OPEN.remove(menu.id) != null) {
            OPEN.put(menu.id, menu);
        }
        menu.window.raise();
    }

    /** Presses the control a hotkey names in the menu worked last; false when it has none. */
    public static boolean press(String token) {
        return active().map(OPEN::get).flatMap(menu -> menu.content).filter(content -> content.press(token))
            .isPresent();
    }

    /** Escape: closes the menu worked last; false when none is open. */
    public static boolean escape() {
        Optional<UUID> last = active();
        last.ifPresent(ControlMenus::close);
        return last.isPresent();
    }

    // ---------------------------------------------------------------------------------------------- ticking

    static void tick() {
        if (OPEN.isEmpty()) {
            return;
        }
        if (CardDock.DOCK.desk() != desk || !ColonyHighlightState.controlling()) {
            closeAll();
            return;
        }
        for (Menu menu : List.copyOf(OPEN.values())) {
            menu.content.ifPresent(Content::tick);
            List<Line> said = ColonyHighlightState.controlLines(menu.id);
            boolean alive = menu.content.map(Content::alive).orElse(false);
            if (!alive && said.isEmpty()) {
                close(menu.id);
                continue;
            }
            lines(menu, said);
            menu.window.title(title(alive ? menu.content : Optional.empty(), said));
        }
    }

    private static Component title(Optional<Content> content, List<Line> said) {
        return content.map(Content::title).orElseGet(() -> said.isEmpty() ? Component.empty()
            : Component.literal(words(said.getFirst())));
    }

    // A line's words, without its pictures and meters.
    private static String words(Line line) {
        StringBuilder words = new StringBuilder();
        for (ColonyLookCard.Row row : ColonyLookCard.rows(List.of(line))) {
            switch (row) {
                case ColonyLookCard.Row.Text text -> words.append(text.text());
                case ColonyLookCard.Row.Signs signs -> signs.signs().forEach(sign -> {
                    if (sign instanceof io.github.izakyl.folkways.core.front.api.ui.Signs.Sign.Word word) {
                        words.append(word.text());
                    } else {
                        words.append("   ");
                    }
                });
                default -> {
                }
            }
        }
        return words.toString().strip();
    }

    // What the card says under its title, as its mark's card says it; the title is the menu's own.
    private static void lines(Menu menu, List<Line> said) {
        if (said.equals(menu.said)) {
            return;
        }
        menu.said = said;
        menu.lines.clearAllChildren();
        for (Line line : said.subList(Math.min(1, said.size()), said.size())) {
            CardLines.of(line, Inks.TEXT).forEach(menu.lines::addChildren);
        }
        menu.lines.setDisplay(said.size() > 1);
        menu.key = -1;
    }

    // ------------------------------------------------------------------------------------------------ laying

    /**
     * Lays each open menu beside its mark as the marks stand this frame, or hides it while its mark is off the screen
     * or the view is not in control mode.
     */
    static void lay(Minecraft minecraft) {
        boolean shown = desk != null && CardDock.DOCK.desk() == desk && Overhead.activeScreen()
            && ColonyHighlightState.controlling();
        for (Menu menu : OPEN.values()) {
            Optional<Vector2f> mark = shown ? ControlMarks.where(menu.id) : Optional.empty();
            menu.window.frame().setDisplay(mark.isPresent());
            if (mark.isEmpty()) {
                menu.laid = null;
                continue;
            }
            ScreenRectangle at = place(menu, mark.get(), menu.side);
            if (covers(at, mark.get())) {
                // Pushed over its own mark by the screen's edge: turned to the first side that leaves the mark clear.
                for (Side side : Side.values()) {
                    ScreenRectangle other = place(menu, mark.get(), side);
                    if (!covers(other, mark.get())) {
                        at = other;
                        break;
                    }
                }
            }
            menu.laid = at;
            int key = at.hashCode();
            if (key != menu.key) {
                menu.key = key;
                ScreenRectangle laid = at;
                menu.window.frame().layout(layout -> layout.left(laid.left()).top(laid.top()).width(laid.width())
                    .height(laid.height()));
            }
        }
    }

    /**
     * Where a menu stands beside a mark: beside it with its title level with the mark, or under or over it with its
     * left edge a little left of the mark, as a menu stands by the pointer; kept on the screen and clear of the view's
     * controls.
     */
    private static ScreenRectangle place(Menu menu, Vector2f mark, Side side) {
        var window = Minecraft.getInstance().getWindow();
        int width = window.getGuiScaledWidth();
        int height = window.getGuiScaledHeight();
        float wide = Mth.clamp(width(menu), NARROWEST, Math.min(WIDEST, width - 2 * EDGE));
        float x = switch (side) {
            case RIGHT -> mark.x() + BESIDE;
            case LEFT -> mark.x() - BESIDE - wide;
            case BELOW, ABOVE -> mark.x() - RAISE;
        };
        x = Mth.clamp(x, EDGE, Math.max(EDGE, width - EDGE - wide));
        float ceiling = OverheadScreen.ceiling(Math.round(x), Math.round(x + wide));
        float floor = floor(x, wide, height);
        float tall = Math.min(height(menu), Math.max(40, Math.min(height * TALLEST, floor - ceiling)));
        float top = switch (side) {
            case RIGHT, LEFT -> mark.y() - RAISE;
            case BELOW -> mark.y() + BESIDE;
            case ABOVE -> mark.y() - BESIDE - tall;
        };
        top = Mth.clamp(top, ceiling, Math.max(ceiling, floor - tall));
        return new ScreenRectangle(Math.round(x), Math.round(top), Math.round(wide), Math.round(tall));
    }

    private static float width(Menu menu) {
        float wide = menu.content.map(Content::width).orElse(0F);
        var font = Minecraft.getInstance().font;
        for (Line line : menu.said) {
            wide = Math.max(wide, font.width(words(line)) + 12);
        }
        return Math.max(wide, Window.compactTitleWidth(menu.window == null ? Component.empty()
            : title(menu.content, menu.said)) + 8);
    }

    private static float height(Menu menu) {
        int count = Math.max(0, menu.said.size() - 1);
        float lines = count == 0 ? 0 : menu.lines.getSizeHeight() > 0 ? menu.lines.getSizeHeight() + 3
            : count * LINE_HEIGHT + 3;
        return TITLE_AND_PLATE + lines + menu.content.map(Content::height).orElse(0F);
    }

    private static float floor(float left, float wide, int height) {
        float floor = height - EDGE;
        for (ScreenRectangle area : OverheadTools.selectedHandler().map(OverheadTools.Handler::reserved)
                .orElse(List.of())) {
            if (area.left() < left + wide && area.right() > left && area.bottom() >= height - BOTTOM_HELD) {
                floor = Math.min(floor, area.top() - 2 * EDGE);
            }
        }
        return floor;
    }

    private static boolean meet(ScreenRectangle one, ScreenRectangle other) {
        return one.left() < other.right() + APART && other.left() < one.right() + APART
            && one.top() < other.bottom() + APART && other.top() < one.bottom() + APART;
    }

    // Whether a rectangle covers a mark, or comes within a few pixels of it.
    private static boolean covers(ScreenRectangle at, Vector2f mark) {
        int reach = 4;
        return mark != null && mark.x() >= at.left() - reach && mark.x() < at.right() + reach
            && mark.y() >= at.top() - reach && mark.y() < at.bottom() + reach;
    }

    /** The open menus as the last frame laid them, for what checks them. */
    public static List<Shown> shown() {
        List<Shown> shown = new ArrayList<>();
        for (Menu menu : OPEN.values()) {
            ScreenRectangle at = menu.laid;
            shown.add(new Shown(menu.id, title(menu.content, menu.said).getString(), at != null,
                at == null ? 0 : at.left(), at == null ? 0 : at.top(), at == null ? 0 : at.right(),
                at == null ? 0 : at.bottom()));
        }
        return shown;
    }

    /** Draws the thin lead from each open menu's mark to its menu, under the menus. */
    static void leads(GuiGraphics graphics) {
        for (Menu menu : OPEN.values()) {
            Optional<Vector2f> mark = ControlMarks.where(menu.id);
            if (menu.laid == null || mark.isEmpty()) {
                continue;
            }
            // From the ring about the mark to the nearest point of the menu's edge, one pixel at a time.
            float x = mark.get().x();
            float y = mark.get().y();
            float toX = Mth.clamp(x, menu.laid.left(), menu.laid.right() - 1);
            float toY = Mth.clamp(y, menu.laid.top(), menu.laid.bottom() - 1);
            float length = (float) Math.hypot(toX - x, toY - y);
            for (float step = 6; step < length; step += 1) {
                int px = Math.round(x + (toX - x) * step / length);
                int py = Math.round(y + (toY - y) * step / length);
                graphics.fill(px, py, px + 1, py + 1, Inks.SELECTED);
            }
        }
    }

    // ----------------------------------------------------------------------------------------------- room

    /** The screen areas the menus cover, in GUI pixels. */
    static List<ScreenRectangle> covered() {
        List<ScreenRectangle> covered = new ArrayList<>();
        for (Menu menu : OPEN.values()) {
            if (menu.laid != null && menu.window.frame().isDisplayed()) {
                covered.add(menu.laid);
            }
        }
        return covered;
    }

    static void reset() {
        closeAll();
    }
}
