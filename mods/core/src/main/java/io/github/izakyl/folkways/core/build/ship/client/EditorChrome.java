package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Shared menu bar, drawing status, notifications and shortcut card. */
final class EditorChrome {

    static final String KEY = "folkways.editor.";
    private static final float ROW_HEIGHT = 20f;
    // Leave room between the two button groups for the title and the district dimensions and seed.
    private static final int SINGLE_ROW_WIDTH = 840;
    private static final int MENU_WIDTH = 150;
    static final float TREE_WIDTH = 180;

    private static final int BAR_INK = 0xE00B1013;
    private static final int RULE = 0x40F2C45A;
    private static final long TOAST_MS = 4500;
    private static final long TROUBLE_MS = 9000;

    /** Leave the viewport centre clear for drops. On narrow screens keep the tree's title accessible. */
    static Window tray(String id, Component title, float height) {
        var screen = Minecraft.getInstance().getWindow();
        boolean beside = screen.getGuiScaledWidth() >= SINGLE_ROW_WIDTH;
        float left = beside ? TREE_WIDTH + 12 : 24;
        float top = barHeight() + (beside ? 6 : 30);
        Window tray = Window.of(id, title, left, top, TREE_WIDTH,
            Math.min(height, screen.getGuiScaledHeight() - top - 36), 110, 90).anchored();
        tray.plate(1f);
        return tray;
    }

    static float barHeight() {
        int width = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        return width < SINGLE_ROW_WIDTH ? 2 * ROW_HEIGHT : ROW_HEIGHT;
    }

    /** How a toast is coloured. */
    enum Tone { INFO, GOOD, BAD }

    /** A line of the key card: the keys, then what they do. */
    record Shortcut(String keys, Component does) {
    }

    private record Toast(UIElement plate, long until) {
    }

    final UIElement root;
    private final String own;
    private final EditorLayers layers;
    private final UIElement bar = new UIElement();
    private final UIElement lead = Rows.strip();
    private final UIElement trail = Rows.strip();
    private final Label summary = new Label();
    private final UIElement dot = new UIElement();
    private final UIElement layerMenu = popup();
    private UIElement opened;
    private Button trigger;
    private final UIElement toasts = new UIElement();
    private final UIElement help = new UIElement();
    private final List<Toast> shown = new ArrayList<>();
    private final Button layerButton;
    private int order;
    private boolean busy;
    private boolean trouble;
    private Component lastSaid = Component.empty();

    /**
     * @param own the editor's own token prefix, for the ids its tests and takes press ({@code folkways.design} or
     *            {@code folkways.ship_editor})
     */
    EditorChrome(String own, Component title, EditorLayers layers) {
        this.own = own;
        this.layers = layers;
        root = new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).top(0)
            .widthPercent(100).heightPercent(100));
        root.setAllowHitTest(false);

        float height = barHeight();
        bar.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).right(0).top(0).height(height)
            .flexDirection(FlexDirection.COLUMN).paddingHorizontal(4));
        bar.style(style -> style.background(new ColorRectTexture(BAR_INK)));
        Tokens.name(bar, KEY + "bar");
        UIElement rule = new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0)
            .right(0).bottom(0).height(1));
        rule.style(style -> style.background(new ColorRectTexture(RULE)));
        rule.setAllowHitTest(false);

        lead.layout(layout -> layout.gapAll(2).flexShrink(0).widthAuto());
        trail.layout(layout -> layout.gapAll(2).flexShrink(0).widthAuto());
        UIElement middle = Rows.strip().layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0)
            .justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER).gapAll(6));
        // The editor's name keeps its width; a long summary beside it is what gives way, cut off inside the strip
        // rather than written over the name and the buttons at the right end.
        middle.setOverflowVisible(false);
        Label named = Rows.value(title.copy().withStyle(ChatFormatting.BOLD));
        named.layout(layout -> layout.flexShrink(0));
        named.textStyle(style -> style.textColor(0xFF000000 | ShipLook.PICKED));
        Tokens.name(named, KEY + "title");
        dot.layout(layout -> layout.width(5).height(5).flexShrink(0));
        Tokens.name(dot, KEY + "progress");
        summary.layout(layout -> layout.flexShrink(1).minWidth(0).widthAuto());
        summary.textStyle(style -> style.textWrap(TextWrap.HIDE).textColor(Inks.QUIET).adaptiveWidth(true));
        Tokens.name(summary, own + ".status");
        middle.addChildren(named, dot, summary);
        UIElement header = Rows.strip().layout(layout -> layout.height(ROW_HEIGHT).gapAll(6));
        if (height > ROW_HEIGHT) {
            lead.layout(layout -> layout.height(ROW_HEIGHT));
            header.addChildren(middle, trail);
            bar.addChildren(header, lead, rule);
        } else {
            header.addChildren(lead, middle, trail);
            bar.addChildren(header, rule);
        }

        layerButton = small(Component.translatable(KEY + "layers"), this::toggleLayers);
        Tokens.name(layerButton, KEY + "layers");
        Tokens.name(layerMenu, KEY + "layers.menu");
        layers.listen(this::fillLayers);
        fillLayers();

        toasts.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).right(8).bottom(8).width(220)
            .flexDirection(FlexDirection.COLUMN).alignItems(AlignItems.FLEX_END).gapAll(3));
        toasts.setAllowHitTest(false);

        help.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).right(0).top(0).bottom(0)
            .alignItems(AlignItems.CENTER).justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER));
        help.setDisplay(false);
        help.setAllowHitTest(false);
        Tokens.name(help, KEY + "help");

        root.addChildren(bar, layerMenu, toasts, help);
        root.addEventListener(UIEvents.TICK, event -> tick());
    }

    // ------------------------------------------------------------------------------------------------ the bar

    static Button small(Component label, Runnable pressed) {
        Button button = barButton(label);
        button.setOnClick(event -> pressed.run());
        return button;
    }

    private static Button barButton(Component label) {
        Button button = new Button().setText(label);
        button.layout(layout -> layout.height(15).paddingHorizontal(5).paddingVertical(0).flexShrink(0));
        return button;
    }

    private static UIElement popup() {
        UIElement menu = new UIElement();
        menu.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).top(barHeight() + 1).width(MENU_WIDTH)
            .flexDirection(FlexDirection.COLUMN).paddingAll(3).gapAll(1));
        menu.style(style -> style.background(new ColorRectTexture(0xFF000000 | Inks.POPUP)));
        menu.setDisplay(false);
        return menu;
    }

    /** Build on open so enabled actions and check counts always reflect the current selection. */
    void menu(String key, Consumer<Menu> fill) {
        String token = KEY + "menu." + key;
        Menu menu = new Menu();
        Button button = barButton(Component.translatable(token));
        button.setOnClick(event -> {
            if (opened != menu.list) {
                menu.list.clearAllChildren();
                fill.accept(menu);
            }
            toggle(button, menu.list);
        });
        Tokens.name(button, token);
        Tokens.name(menu.list, token + ".items");
        lead.addChildren(button);
        root.addChildren(menu.list);
    }

    final class Menu {
        private final UIElement list = popup();

        Button item(String key, Component label, Runnable pressed) {
            return item(key, label, "", pressed);
        }

        Button item(String key, Component label, String shortcut, Runnable pressed) {
            Button row = new Button().noText();
            Tokens.name(row, own + "." + key);
            row.addClass("folkways_nav");
            row.layout(layout -> layout.widthPercent(100).height(18).paddingHorizontal(4)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(4));
            Label keys = Rows.value(Component.literal(shortcut));
            keys.textStyle(style -> style.textColor(Inks.PALE));
            row.addChildren(Rows.name(label), keys);
            row.setOnClick(event -> {
                closeMenu();
                pressed.run();
            });
            list.addChildren(row);
            return row;
        }
    }

    void tools(Component label, Runnable openTray) {
        lead.addChildren(layerButton);
        UIElement line = new UIElement().layout(layout -> layout.width(1).height(11).flexShrink(0).marginHorizontal(2));
        line.style(style -> style.background(new ColorRectTexture(0x30FFFFFF)));
        Button tray = small(label, openTray);
        Tokens.name(tray, own + ".tray");
        lead.addChildren(line, tray);
    }

    TextField name(String placeholder) {
        TextField name = new TextField();
        name.layout(layout -> layout.width(96).height(14).flexShrink(0));
        name.textFieldStyle(style -> style.placeholder(Rows.placeholder(Component.translatable(placeholder))));
        Tokens.name(name, own + ".name");
        trail.addChildren(name);
        return name;
    }

    Button trail(String key, Component label, Runnable pressed) {
        Button button = small(label, pressed);
        Tokens.name(button, own + "." + key);
        trail.addChildren(button);
        return button;
    }

    void helpButton() {
        Button question = small(Component.literal("?"), this::toggleHelp);
        Tokens.name(question, KEY + "help.toggle");
        question.style(style -> style.tooltips(Component.translatable(KEY + "help")));
        trail.addChildren(question);
    }

    /** What the drawing comes to, beside the title. */
    void summary(Component text) {
        summary.setText(text);
    }

    Component summary() {
        return summary.getText();
    }

    /** Whether a drawing is under way; the dot pulses while it is. */
    void busy(boolean drawing) {
        busy = drawing;
        if (drawing) {
            trouble = false;
        }
    }

    // ---------------------------------------------------------------------------------------------- layers

    private void toggleLayers() {
        toggle(layerButton, layerMenu);
    }

    private void toggle(Button button, UIElement menu) {
        boolean show = opened != menu;
        closeMenu();
        if (show) {
            opened = menu;
            trigger = button;
            button.addClass("folkways_chosen");
            float x = Math.min(button.getPositionX(), Math.max(0, root.getSizeWidth() - MENU_WIDTH));
            menu.layout(layout -> layout.left(x));
            menu.setDisplay(true);
        }
    }

    boolean closeMenu() {
        if (opened == null) {
            return false;
        }
        opened.setDisplay(false);
        trigger.removeClass("folkways_chosen");
        opened = null;
        trigger = null;
        return true;
    }

    void dismissOutside(double x, double y) {
        if (opened != null && !contains(opened, x, y) && !contains(trigger, x, y)) {
            closeMenu();
        }
    }

    private static boolean contains(UIElement element, double x, double y) {
        return x >= element.getPositionX() && x < element.getPositionX() + element.getSizeWidth()
            && y >= element.getPositionY() && y < element.getPositionY() + element.getSizeHeight();
    }

    private void fillLayers() {
        layerMenu.clearAllChildren();
        for (EditorLayers.Layer layer : layers.offered()) {
            boolean on = layers.on(layer);
            Button row = new Button().noText();
            row.addClass("folkways_nav");
            row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).height(15)
                .alignItems(AlignItems.CENTER).gapAll(5).paddingHorizontal(3));
            UIElement box = new UIElement().layout(layout -> layout.width(7).height(7).flexShrink(0));
            int ink = on ? 0xFF000000 | swatch(layer) : 0x00000000;
            box.style(style -> style.background(new ColorRectTexture(ink)));
            UIElement frame = new UIElement().layout(layout -> layout.width(9).height(9).flexShrink(0).paddingAll(1)
                .alignItems(AlignItems.CENTER).justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER));
            frame.style(style -> style.background(new ColorRectTexture(0xFF000000 | swatch(layer) & 0x7F7F7F)));
            frame.addChildren(box);
            Label name = Rows.name(Component.translatable(KEY + "layer." + layer.key));
            name.textStyle(style -> style.textColor(on ? Inks.TEXT : Inks.QUIET));
            Label keys = Rows.value(Component.literal(layer == EditorLayers.Layer.WIRING ? "X" : ""));
            keys.textStyle(style -> style.textColor(Inks.PALE));
            row.addChildren(frame, name, keys);
            row.setOnClick(event -> layers.toggle(layer));
            row.style(style -> style.tooltips(Component.translatable(KEY + "layer." + layer.key + ".tip")));
            // The wiring layer keeps the id the wiring button had.
            Tokens.name(row, layer == EditorLayers.Layer.WIRING ? "folkways.design.wiring" : KEY + "layer." + layer.key);
            layerMenu.addChildren(row);
        }
        layerButton.setText(Component.translatable(KEY + "layers.count",
            layers.offered().stream().filter(layers::on).count()));
    }

    private static int swatch(EditorLayers.Layer layer) {
        return switch (layer) {
            case WIRING -> ShipLook.typeColor("shaft");
            case PORTS -> ShipLook.typeColor("walk");
            case REFUSED -> ShipLook.CLASH;
            case BALANCE -> ShipLook.BALANCE;
            case EXCLUDED -> 0x9AA3A8;
        };
    }

    // ---------------------------------------------------------------------------------------------- toasts

    /** Says how something went, at the bottom right, for a few seconds; trouble stays longer and marks the dot. */
    void toast(Component text, Tone tone) {
        lastSaid = text;
        if (tone == Tone.BAD) {
            trouble = true;
        }
        float wide = Math.min(220, net.minecraft.client.Minecraft.getInstance().font.width(text) + 16);
        UIElement plate = Rows.strip().layout(layout -> layout.heightAuto().minHeight(16).width(wide)
            .paddingRight(6).gapAll(5).alignItems(AlignItems.STRETCH));
        plate.style(style -> style.background(new ColorRectTexture(0xE60B1013)));
        int ink = switch (tone) {
            case INFO -> 0xFF8CC8FF;
            case GOOD -> 0xFF9BDB7F;
            case BAD -> 0xFFFF6F5E;
        };
        UIElement marker = new UIElement().layout(layout -> layout.width(2).flexShrink(0));
        marker.style(style -> style.background(new ColorRectTexture(ink)));
        Label words = Rows.text(text);
        words.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).paddingVertical(3));
        words.textStyle(style -> style.textColor(tone == Tone.BAD ? 0xFFFFC9BF : Inks.TEXT));
        for (Toast older : shown) {
            older.plate().getChildren().stream().filter(Label.class::isInstance)
                .forEach(label -> Tokens.name(label, KEY + "toast.old"));
        }
        Tokens.name(words, KEY + "toast");
        plate.addChildren(marker, words);
        shown.add(new Toast(plate, Util.getMillis() + (tone == Tone.BAD ? TROUBLE_MS : TOAST_MS)));
        toasts.addChildren(plate);
        while (shown.size() > 3) {
            toasts.removeChild(shown.removeFirst().plate());
        }
    }

    /** Clears the dot's trouble, once what went wrong is put right. */
    void settled() {
        trouble = false;
    }

    private void tick() {
        // Windows are siblings of the chrome root. Raising a menu inside the root alone cannot clear them.
        if (order != Window.aboveWindows()) {
            order = Window.aboveWindows();
            root.style(style -> style.zIndex(order));
        }
        long now = Util.getMillis();
        shown.removeIf(toast -> {
            if (toast.until() < now) {
                toasts.removeChild(toast.plate());
                return true;
            }
            return false;
        });
        int ink;
        if (busy) {
            double wave = 0.5 + 0.5 * Math.sin(now / 140.0);
            ink = ((int) (90 + 165 * wave) << 24) | (Inks.BUSY & 0xFFFFFF);
        } else if (trouble) {
            ink = 0xFFFF6F5E;
        } else {
            ink = 0xFF5FA36B;
        }
        dot.style(style -> style.background(new ColorRectTexture(ink)).tooltips(busy
            ? Component.translatable(KEY + "drawing") : lastSaid));
    }

    // ------------------------------------------------------------------------------------------------ help

    void shortcuts(List<Shortcut> lines) {
        help.clearAllChildren();
        UIElement card = new UIElement().layout(layout -> layout.width(250).flexDirection(FlexDirection.COLUMN)
            .paddingAll(8).gapAll(2));
        card.style(style -> style.background(new ColorRectTexture(0xF00B1013)));
        card.addChildren(EditorRail.title(Component.translatable(KEY + "help")));
        for (Shortcut line : lines) {
            UIElement row = Rows.strip().layout(layout -> layout.height(12).gapAll(8));
            Label keys = Rows.value(Component.literal(line.keys()));
            keys.layout(layout -> layout.width(78).flexShrink(0));
            keys.textStyle(style -> style.textColor(0xFF000000 | ShipLook.PICKED));
            Label does = Rows.name(line.does());
            does.textStyle(style -> style.textColor(Inks.TEXT));
            row.addChildren(keys, does);
            card.addChildren(row);
        }
        Label close = Rows.note(Component.translatable(KEY + "help.close"));
        close.layout(layout -> layout.marginTop(4));
        card.addChildren(close);
        help.addChildren(card);
    }

    void toggleHelp() {
        help.setDisplay(!help.isDisplayed());
    }

    boolean helpShown() {
        return help.isDisplayed();
    }

    void hideHelp() {
        help.setDisplay(false);
    }
}
