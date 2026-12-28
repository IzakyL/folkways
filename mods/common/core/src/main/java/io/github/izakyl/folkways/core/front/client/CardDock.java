package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.ui.Confirms;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

/**
 * The selected world card in the view from above: one LDLib2 window whose widget is one of the
 * view's children, laid as the command view lays its card. It shows one {@link Dock.Content} at a time, the button
 * that opens the same thing in the book under it. A press that lands on it is its own, before the view's tools.
 *
 * <p>The selected card stands beside its subject, laid again each frame where
 * the facility shows, above every card of the world and hiding those it covers, even where the facility itself is
 * hidden behind blocks. Whatever it shows, and every picker it opens, stands on the see-through plate the world's
 * own cards stand on, as everything over the view from above does.
 */
final class CardDock implements Dock.Host {
    static final CardDock DOCK = new CardDock();
    static final String ID = "folkways_dock";
    static final int MIN_HEIGHT = 60;
    private static final String KEY = "folkways.dock.";
    private static final float EDGE = 2;
    private static final float FOOTER = 30;
    /** The title bar, the plate's padding about it and the body, and the gap between them. */
    private static final float TITLE_AND_PLATE = 22 + 8 + 4;
    private static final float COMPACT_TITLE_AND_PLATE = Window.COMPACT_CHROME;
    /** How far above its spot a standing card's bottom edge is, so the spot itself stays in sight. */
    private static final float LIFT = 4;
    /** A standing card's most of the screen's height and width, and the least it is shortened or narrowed to. */
    private static final float STANDING_TALL = 0.6F;
    private static final float STANDING_WIDE = 0.6F;
    private static final float STANDING_SHORTEST = 80;
    private static final float STANDING_NARROWEST = 180;
    /** How short of its height a card may stand over its facility rather than hang under it. */
    private static final float SHORTENED = 0.75F;
    /** What the tool holds this near the bottom, as the squad strip, a standing card keeps above. */
    private static final int BOTTOM_HELD = 48;

    private Screen screen;
    private ModularUI ui;
    private UIElement desk;
    private Window window;
    private UIElement holder;
    private UIElement footer;
    private Button inBook;
    private Dock.Content content;
    private ResourceLocation shownIn;
    private Component titled;
    private int laid = -1;
    private boolean hiding;
    private ScreenRectangle stood;
    private Vec3 lastCamera;
    private Matrix4f lastView;
    private Matrix4f lastProjection;
    private float lastPartialTick;
    private final Set<Integer> captured = new HashSet<>();

    private CardDock() {
    }

    // -------------------------------------------------------------------------------------------- the widget

    /** Called for every (re)initialisation of the view's screen; the widget must be added again each time. */
    void attach(Screen target, Consumer<ModularUI.ModularUIWidget> add) {
        if (screen != target) {
            detach();
            screen = target;
            UIElement root = new UIElement().layout(layout -> layout.widthPercent(100).heightPercent(100));
            root.addClass("folkways_desk");
            root.setAllowHitTest(false);
            DeskTextures.installPopups(root);
            window = Window.of(ID, Component.empty(), 0, 0, Dock.WIDTH, 160, 120, MIN_HEIGHT);
            window.setOnClose(() -> {
                if (!hiding) {
                    put(null);
                }
            });
            holder = new UIElement().layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1)
                .minHeight(0));
            inBook = new Button().setText(Component.translatable(KEY + "in_book"));
            inBook.style(style -> style.tooltips(Component.translatable(KEY + "in_book.tip")));
            inBook.setOnClick(event -> Optional.ofNullable(content).flatMap(Dock.Content::inBook)
                .ifPresent(Runnable::run));
            Tokens.name(inBook, KEY + "in_book");
            footer = Rows.actions(inBook);
            footer.layout(layout -> layout.flexShrink(0));
            UIElement page = Rows.page().addChildren(holder, footer);
            page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
            window.body().addChildren(page);
            root.addChildren(window.frame());
            desk = root;
            ui = new ModularUI(UI.of(root, List.of(
                StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
                StylesheetManager.INSTANCE.getStylesheetSafe(
                    PlatformIds.of("folkways_core", "lss/desk.lss")))),
                Minecraft.getInstance().player);
            // What was shown when the view last closed is shown again; it went with its widget.
            if (content != null) {
                Dock.Content kept = content;
                content = null;
                show(kept);
            }
        }
        ui.setScreenAndInit(target);
        add.accept(ui.getWidget());
        laid = -1;
    }

    private void detach() {
        stood = null;
        lastCamera = null;
        if (ui != null) {
            ui.onRemoved();
        }
        ui = null;
        screen = null;
        window = null;
        holder = null;
        footer = null;
        inBook = null;
        desk = null;
        captured.clear();
    }

    boolean attachedTo(Screen target) {
        return ui != null && screen == target;
    }

    // ------------------------------------------------------------------------------------------- what is shown

    @Override
    public boolean show(Dock.Content shown) {
        if (ui == null || !Overhead.activeScreen()) {
            return false;
        }
        put(shown);
        return true;
    }

    @Override
    public void close(Dock.Content shown) {
        if (shown != null && shown == content) {
            put(null);
        }
    }

    @Override
    public Optional<Dock.Content> shown() {
        return Optional.ofNullable(content);
    }

    /**
     * The subject in world coordinates, including a moving structure's transform. The inspector of a shape being handed
     * over has none: the shape is still being worked, so the camera stays where it is.
     */
    Optional<Vec3> subject() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return Optional.empty();
        }
        return shown().filter(card -> !card.inspects()).flatMap(Dock.Content::stands).map(spot ->
            Placed.at(minecraft.level, spot.site(), 1.0F).point(spot.at().subtract(Vec3.atLowerCornerOf(spot.site()))));
    }

    @Override
    public UIElement desk() {
        return desk;
    }

    /** Puts the content in the dock in place of what was there, or empties it. */
    private void put(Dock.Content next) {
        Dock.Content before = content;
        content = next;
        titled = null;
        if (before != null && before != next) {
            before.closed();
        }
        if (window == null) {
            return;
        }
        holder.clearAllChildren();
        window.titleActions(List.of());
        if (next == null) {
            stood = null;
            hiding = true;
            window.close();
            hiding = false;
            return;
        }
        shownIn = OverheadTools.mode();
        window.frame().setDisplay(true);
        window.compactTitle(next.compact());
        holder.addChildren(next.body());
        window.titleActions(next.titleActions());
        boolean booked = next.inBook().isPresent();
        footer.setDisplay(booked);
        window.title(next.title());
        if (!window.isOpen()) {
            window.open();
        }
        window.raise();
        laid = -1;
    }

    void tick() {
        if (ui == null) {
            return;
        }
        if (Minecraft.getInstance().screen != screen) {
            detach();
            return;
        }
        ui.tick();
        if (content == null) {
            return;
        }
        // What was picked in one mode is put away in another, which docks its own.
        if (!OverheadTools.mode().equals(shownIn) || !content.alive()) {
            put(null);
            return;
        }
        content.tick();
        if (content == null) {
            return;
        }
        Component title = content.title();
        if (!Objects.equals(title, titled)) {
            titled = title;
            window.title(title);
        }
    }

    /**
     * Lays a standing content where its spot shows this frame, before the world's cards are drawn: its bottom edge
     * centred over the spot, under whatever of the view's controls along the top it would meet, or under the
     * facility's foot where there is no room over it. It is never taller than {@link #STANDING_TALL} of the screen,
     * nor wider than {@link #STANDING_WIDE} of it (its body scrolls), and keeps above what the tool holds along the
     * bottom, such as the squad strip. While the spot is unknown or behind the camera it is hidden.
     */
    void stand(Minecraft minecraft, Vec3 camera, Matrix4f view, Matrix4f projection, float partialTick) {
        stood = null;
        lastCamera = camera;
        lastView = new Matrix4f(view);
        lastProjection = new Matrix4f(projection);
        lastPartialTick = partialTick;
        if (content == null || window == null || !window.isOpen()
            || minecraft.screen != screen || minecraft.level == null) {
            return;
        }
        var mc = minecraft.getWindow();
        int width = mc.getGuiScaledWidth();
        int height = mc.getGuiScaledHeight();
        float preferred = content.width();
        if (content.compact()) {
            preferred = Math.max(preferred, Window.compactTitleWidth(content.title(), content.titleActions().size()) + 8);
        }
        float wide = Math.min(Math.min(Math.min(Dock.WIDTH, preferred),
            Math.max(STANDING_NARROWEST, width * STANDING_WIDE)), width - 2 * EDGE);
        float wanted = content.height() + (content.compact() ? COMPACT_TITLE_AND_PLATE : TITLE_AND_PLATE)
            + (content.inBook().isPresent() ? FOOTER : 0);
        float shortest = Math.min(STANDING_SHORTEST, wanted);
        float tall = Math.min(wanted, Math.max(shortest, height * STANDING_TALL));
        float left = width - EDGE - wide;
        float ceiling = OverheadScreen.ceiling(Math.round(left), Math.round(left + wide));
        float floor = floor(left, wide, height);
        tall = Math.min(tall, Math.max(shortest, floor - ceiling));
        float top = floor - tall;
        Optional<Dock.Spot> spot = content.stands();
        Optional<Vector2f> over = spot.flatMap(at -> onScreen(minecraft, at.site(), at.at(), camera, view, projection,
            partialTick));
        window.frame().setDisplay(over.isPresent());
        if (over.isEmpty()) {
            return;
        }
        if (over.isPresent()) {
            float x = over.get().x();
            float y = over.get().y();
            left = Mth.clamp(x - wide / 2, EDGE, width - EDGE - wide);
            ceiling = OverheadScreen.ceiling(Math.round(left), Math.round(left + wide));
            floor = floor(left, wide, height);
            float foot = onScreen(minecraft, spot.get().site(), Vec3.atBottomCenterOf(spot.get().site()), camera,
                view, projection, partialTick).map(Vector2f::y).orElse(y);
            float under = Math.max(y, foot) + 2 * LIFT;
            float above = y - LIFT - ceiling;
            float below = floor - under;
            // Over the facility while it fits there, a little shortened if need be; under its foot only when it does
            // not, and in whichever has more room, shortened to it, when neither does.
            if (above >= tall || above >= Math.max(shortest, tall * SHORTENED) && above >= below) {
                tall = Math.min(tall, above);
                top = y - LIFT - tall;
            } else if (below >= tall) {
                top = under;
            } else if (above >= below) {
                tall = Math.max(shortest, above);
                top = y - LIFT - tall;
            } else {
                tall = Math.max(shortest, below);
                top = under;
            }
            top = Mth.clamp(top, ceiling, Math.max(ceiling, floor - tall));
        }
        stood = new ScreenRectangle(Math.round(left), Math.round(top), Math.round(wide), Math.round(tall));
        int key = stood.hashCode();
        if (key != laid) {
            laid = key;
            ScreenRectangle at = stood;
            window.frame().layout(layout -> layout.left(at.left()).top(at.top()).width(at.width())
                .height(at.height()));
        }
    }

    /** How low a standing card between these edges may reach: over what the selected tool holds along the bottom. */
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

    // Where a point stored near the site shows on screen, in GUI pixels; empty behind the camera.
    private static Optional<Vector2f> onScreen(Minecraft minecraft, BlockPos site, Vec3 stored, Vec3 camera,
            Matrix4f view, Matrix4f projection, float partialTick) {
        Vec3 at = Placed.at(minecraft.level, site, partialTick).point(stored.subtract(Vec3.atLowerCornerOf(site)));
        Vector4f clip = projection.transform(new Vector4f(view.transformPosition(at.subtract(camera).toVector3f()),
            1.0F));
        if (clip.w() <= 0.0F) {
            return Optional.empty();
        }
        var window = minecraft.getWindow();
        return Optional.of(new Vector2f((clip.x() / clip.w() + 1.0F) / 2.0F * window.getGuiScaledWidth(),
            (1.0F - clip.y() / clip.w()) / 2.0F * window.getGuiScaledHeight()));
    }

    @Override
    public Optional<Vector2f> project(Dock.Spot spot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (lastCamera == null || minecraft.level == null || minecraft.screen != screen) {
            return Optional.empty();
        }
        return onScreen(minecraft, spot.site(), spot.at(), lastCamera, lastView, lastProjection, lastPartialTick);
    }

    /** Where a standing card stands this frame, in GUI pixels; empty when none does. */
    Optional<ScreenRectangle> standing() {
        return Optional.ofNullable(stood);
    }

    /** Presses what Enter presses in the content shown; false when it has nothing for Enter. */
    boolean enter() {
        return content != null && window != null && window.isOpen() && Confirms.press(holder);
    }

    /** Escape: puts the content away; an inspector lets go of the shape with it. False when nothing was docked. */
    boolean escape() {
        if (content == null) {
            return false;
        }
        boolean inspecting = content.inspects();
        put(null);
        if (inspecting) {
            BookTools.drop();
        }
        return true;
    }

    boolean inspecting() {
        return content != null && content.inspects();
    }

    // ----------------------------------------------------------------------------------------- pointer routing

    List<ScreenRectangle> covered() {
        if (window == null || !window.isOpen() || !window.frame().isDisplayed()) {
            return List.of();
        }
        UIElement frame = window.frame();
        return List.of(new ScreenRectangle(Math.round(frame.getPositionX()), Math.round(frame.getPositionY()),
            Math.round(frame.getSizeWidth()), Math.round(frame.getSizeHeight())));
    }

    private boolean over(double x, double y) {
        if (ui == null) {
            return false;
        }
        ui.refreshHoveredElementAtScreen((float) x, (float) y);
        return ui.getLastHoveredElement() != null;
    }

    boolean pressed(double x, double y, int button) {
        if (!over(x, y)) {
            if (ui != null && ui.getFocusedElement() != null) {
                ui.clearFocus();
            }
            return false;
        }
        captured.add(button);
        ui.getWidget().mouseClicked(x, y, button);
        return true;
    }

    boolean dragged(double x, double y, int button, double dx, double dy) {
        if (!captured.contains(button)) {
            return false;
        }
        ui.getWidget().mouseDragged(x, y, button, dx, dy);
        return true;
    }

    boolean released(double x, double y, int button) {
        if (!captured.remove(button)) {
            return false;
        }
        if (ui != null) {
            ui.getWidget().mouseReleased(x, y, button);
        }
        return true;
    }

    boolean scrolled(double x, double y, double dx, double dy) {
        if (!over(x, y)) {
            return false;
        }
        ui.getWidget().mouseScrolled(x, y, dx, dy);
        return true;
    }

    /** Whether a field of the dock is being typed in, which keeps the keys it takes. */
    boolean typing() {
        return ui != null && ui.getFocusedElement() instanceof TextField;
    }

    /** A key for the field being typed in; Escape and Enter leave it. */
    boolean keyed(int keyCode, int scanCode, int modifiers) {
        if (!typing()) {
            return false;
        }
        if (keyCode == InputConstants.KEY_ESCAPE || keyCode == InputConstants.KEY_RETURN
            || keyCode == InputConstants.KEY_NUMPADENTER) {
            ui.clearFocus();
            return keyCode == InputConstants.KEY_ESCAPE;
        }
        ui.getWidget().keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    boolean typed(char typed, int modifiers) {
        if (!typing()) {
            return false;
        }
        ui.getWidget().charTyped(typed, modifiers);
        return true;
    }

    void reset() {
        put(null);
    }
}
